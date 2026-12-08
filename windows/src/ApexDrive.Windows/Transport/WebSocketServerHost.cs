using System.Collections.Concurrent;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Net.WebSockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;

namespace ApexDrive.Windows.Transport;

/// <summary>
/// Lightweight built-in TcpListener-based HTTP + RFC-6455 WebSocket server for Windows.
/// Uses TcpListener(IPAddress.Any, port) so standard (non-Administrator) users can start
/// without netsh urlacl reservations:
/// - ws://0.0.0.0:53536/  (56-byte APEX binary driving stream + 12-byte ACK1 reply)
/// - ws://0.0.0.0:53537/  (30 Hz telemetry JSON out + button-box events/ACKs in)
/// - http://0.0.0.0:5173/ (serves web/dist mobile cockpit & dashboard + /api/dash)
/// </summary>
public sealed partial class WebSocketServerHost : IDisposable
{
    private const string WebSocketGuid = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

    [GeneratedRegex("^[a-zA-Z0-9_-]+$", RegexOptions.Compiled)]
    private static partial Regex ValidDashIdRegex();

    private readonly TcpListener _wsDrivingListener = new(IPAddress.Any, 53536);
    private readonly TcpListener _wsTelemetryListener = new(IPAddress.Any, 53537);
    private readonly TcpListener _httpStaticListener = new(IPAddress.Any, 5173);
    private readonly ConcurrentDictionary<Guid, (WebSocket Socket, SemaphoreSlim Lock)> _telemetryClients = new();
    private readonly ConcurrentDictionary<string, string> _sharedDashboards = new();
    private readonly string _dashStoreDir;
    private readonly string _staticRoot;
    private CancellationTokenSource? _cts;

    public event Action<byte[], string, Func<byte[], Task>>? BinaryDrivingMessageReceived;
    public event Action<string, string, Func<string, Task>>? TelemetryButtonMessageReceived;
    public event Action? TelemetryClientConnected;

    public int TelemetryClientCount => _telemetryClients.Count;

    public WebSocketServerHost(string staticRoot)
    {
        _staticRoot = staticRoot;
        _dashStoreDir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "ApexDrive", "Dashboards");
        try { Directory.CreateDirectory(_dashStoreDir); } catch { }
    }

    public void Start()
    {
        Stop();
        _cts = new CancellationTokenSource();

        _wsDrivingListener.Start();
        _wsTelemetryListener.Start();
        _httpStaticListener.Start();

        _ = AcceptWsLoopAsync(_wsDrivingListener, isDriving: true, _cts.Token);
        _ = AcceptWsLoopAsync(_wsTelemetryListener, isDriving: false, _cts.Token);
        _ = AcceptStaticLoopAsync(_cts.Token);
    }

    public void Stop()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;

        foreach (var (_, entry) in _telemetryClients)
        {
            try { entry.Socket.Abort(); entry.Socket.Dispose(); } catch { }
        }
        _telemetryClients.Clear();

        SafeStop(_wsDrivingListener);
        SafeStop(_wsTelemetryListener);
        SafeStop(_httpStaticListener);
    }

    public async Task BroadcastTelemetryJsonAsync(string json)
    {
        if (_telemetryClients.IsEmpty) return;
        byte[] bytes = Encoding.UTF8.GetBytes(json);
        foreach (var (id, entry) in _telemetryClients)
        {
            if (entry.Socket.State != WebSocketState.Open)
            {
                _telemetryClients.TryRemove(id, out _);
                continue;
            }
            bool acquired = false;
            try
            {
                await entry.Lock.WaitAsync(CancellationToken.None).ConfigureAwait(false);
                acquired = true;
                if (entry.Socket.State == WebSocketState.Open)
                {
                    await entry.Socket.SendAsync(bytes, WebSocketMessageType.Text, true, CancellationToken.None).ConfigureAwait(false);
                }
            }
            catch
            {
                _telemetryClients.TryRemove(id, out _);
            }
            finally
            {
                if (acquired)
                {
                    try { entry.Lock.Release(); } catch (ObjectDisposedException) { }
                }
            }
        }
    }

    private async Task AcceptWsLoopAsync(TcpListener listener, bool isDriving, CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try
            {
                TcpClient client = await listener.AcceptTcpClientAsync(ct).ConfigureAwait(false);
                client.NoDelay = true;
                _ = HandleWsTcpClientAsync(client, isDriving, ct);
            }
            catch (OperationCanceledException) { break; }
            catch (SocketException) when (ct.IsCancellationRequested) { break; }
            catch { }
        }
    }

    private async Task HandleWsTcpClientAsync(TcpClient client, bool isDriving, CancellationToken ct)
    {
        string remoteIp = (client.Client.RemoteEndPoint as IPEndPoint)?.Address.ToString() ?? "127.0.0.1";
        NetworkStream stream = client.GetStream();
        try
        {
            var req = await ReadHttpRequestHeadersAsync(stream, ct).ConfigureAwait(false);
            if (req is null || !req.Headers.TryGetValue("sec-websocket-key", out string? wsKey) || string.IsNullOrWhiteSpace(wsKey))
            {
                await WriteHttpResponseAsync(stream, 400, "Bad Request", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes("Expected WebSocket upgrade")).ConfigureAwait(false);
                return;
            }

            string acceptKey = Convert.ToBase64String(SHA1.HashData(Encoding.ASCII.GetBytes(wsKey.Trim() + WebSocketGuid)));
            string upgradeResponse =
                "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                $"Sec-WebSocket-Accept: {acceptKey}\r\n\r\n";
            await stream.WriteAsync(Encoding.ASCII.GetBytes(upgradeResponse), ct).ConfigureAwait(false);
            await stream.FlushAsync(ct).ConfigureAwait(false);

            using WebSocket ws = WebSocket.CreateFromStream(stream, isServer: true, subProtocol: null, keepAliveInterval: TimeSpan.FromSeconds(15));
            await HandleWebSocketClientAsync(ws, remoteIp, isDriving, ct).ConfigureAwait(false);
        }
        catch { }
        finally
        {
            try { stream.Dispose(); } catch { }
            try { client.Dispose(); } catch { }
        }
    }

    private async Task HandleWebSocketClientAsync(WebSocket ws, string remoteIp, bool isDriving, CancellationToken ct)
    {
        var id = Guid.NewGuid();
        var sendLock = new SemaphoreSlim(1, 1);
        if (!isDriving)
        {
            _telemetryClients[id] = (ws, sendLock);
            TelemetryClientConnected?.Invoke();
        }

        byte[] buffer = new byte[8192];
        try
        {
            while (ws.State == WebSocketState.Open && !ct.IsCancellationRequested)
            {
                var result = await ws.ReceiveAsync(buffer, ct).ConfigureAwait(false);
                if (result.MessageType == WebSocketMessageType.Close) break;

                if (isDriving && result.MessageType == WebSocketMessageType.Binary)
                {
                    byte[] payload = buffer.AsSpan(0, result.Count).ToArray();
                    BinaryDrivingMessageReceived?.Invoke(payload, remoteIp, async ack =>
                    {
                        bool acquired = false;
                        try
                        {
                            await sendLock.WaitAsync(CancellationToken.None).ConfigureAwait(false);
                            acquired = true;
                            if (ws.State == WebSocketState.Open)
                                await ws.SendAsync(ack, WebSocketMessageType.Binary, true, CancellationToken.None).ConfigureAwait(false);
                        }
                        catch (ObjectDisposedException) { }
                        finally { if (acquired) try { sendLock.Release(); } catch (ObjectDisposedException) { } }
                    });
                }
                else if (!isDriving && result.MessageType == WebSocketMessageType.Text)
                {
                    string text = Encoding.UTF8.GetString(buffer, 0, result.Count);
                    TelemetryButtonMessageReceived?.Invoke(text, remoteIp, async reply =>
                    {
                        bool acquired = false;
                        try
                        {
                            await sendLock.WaitAsync(CancellationToken.None).ConfigureAwait(false);
                            acquired = true;
                            if (ws.State == WebSocketState.Open)
                                await ws.SendAsync(Encoding.UTF8.GetBytes(reply), WebSocketMessageType.Text, true, CancellationToken.None).ConfigureAwait(false);
                        }
                        catch (ObjectDisposedException) { }
                        finally { if (acquired) try { sendLock.Release(); } catch (ObjectDisposedException) { } }
                    });
                }
            }
        }
        catch { }
        finally
        {
            _telemetryClients.TryRemove(id, out _);
            try { ws.Dispose(); } catch { }
            try { sendLock.Dispose(); } catch { }
        }
    }

    private async Task AcceptStaticLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try
            {
                TcpClient client = await _httpStaticListener.AcceptTcpClientAsync(ct).ConfigureAwait(false);
                _ = HandleHttpClientAsync(client, ct);
            }
            catch (OperationCanceledException) { break; }
            catch (SocketException) when (ct.IsCancellationRequested) { break; }
            catch { }
        }
    }

    private async Task HandleHttpClientAsync(TcpClient client, CancellationToken ct)
    {
        using var _ = client;
        await using NetworkStream stream = client.GetStream();
        try
        {
            var req = await ReadHttpRequestHeadersAsync(stream, ct).ConfigureAwait(false);
            if (req is null) return;

            if (req.Method.Equals("OPTIONS", StringComparison.OrdinalIgnoreCase))
            {
                await WriteHttpResponseAsync(stream, 204, "No Content", "text/plain; charset=utf-8", []).ConfigureAwait(false);
                return;
            }

            string rawPath = req.Path;
            if ((rawPath.Equals("/api/dash", StringComparison.OrdinalIgnoreCase) ||
                 rawPath.Equals("/api/dash/push", StringComparison.OrdinalIgnoreCase)) &&
                req.Method.Equals("POST", StringComparison.OrdinalIgnoreCase))
            {
                await HandlePublishDashAsync(stream, req, ct).ConfigureAwait(false);
                return;
            }

            if (rawPath.StartsWith("/api/dash/", StringComparison.OrdinalIgnoreCase) &&
                req.Method.Equals("GET", StringComparison.OrdinalIgnoreCase))
            {
                await HandleGetDashAsync(stream, rawPath["/api/dash/".Length..]).ConfigureAwait(false);
                return;
            }

            if (!Directory.Exists(_staticRoot))
            {
                await WriteHttpResponseAsync(stream, 404, "Not Found", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes("Static web root missing")).ConfigureAwait(false);
                return;
            }

            string rel = rawPath.TrimStart('/');
            if (string.IsNullOrEmpty(rel)) rel = "index.html";
            string rootFull = Path.GetFullPath(_staticRoot);
            if (!rootFull.EndsWith(Path.DirectorySeparatorChar)) rootFull += Path.DirectorySeparatorChar;
            string full = Path.GetFullPath(Path.Combine(rootFull, rel));
            if (!full.StartsWith(rootFull, StringComparison.OrdinalIgnoreCase) || !File.Exists(full))
            {
                await WriteHttpResponseAsync(stream, 404, "Not Found", "text/plain; charset=utf-8", []).ConfigureAwait(false);
                return;
            }

            string contentType = Path.GetExtension(full).ToLowerInvariant() switch
            {
                ".html" => "text/html; charset=utf-8",
                ".js" or ".mjs" => "application/javascript; charset=utf-8",
                ".css" => "text/css; charset=utf-8",
                ".json" => "application/json; charset=utf-8",
                ".svg" => "image/svg+xml",
                ".png" => "image/png",
                _ => "application/octet-stream"
            };
            byte[] data = await File.ReadAllBytesAsync(full, ct).ConfigureAwait(false);
            await WriteHttpResponseAsync(stream, 200, "OK", contentType, data).ConfigureAwait(false);
        }
        catch { }
    }

    private async Task HandlePublishDashAsync(NetworkStream stream, ParsedHttpRequest req, CancellationToken ct)
    {
        if (req.ContentLength > 1_500_000)
        {
            await WriteHttpResponseAsync(stream, 413, "Payload Too Large", "text/plain; charset=utf-8", []).ConfigureAwait(false);
            return;
        }
        string body = await ReadHttpBodyAsync(stream, req, 1_500_000, ct).ConfigureAwait(false);
        if (body.Length > 1_500_000 || string.IsNullOrWhiteSpace(body))
        {
            await WriteHttpResponseAsync(stream, 400, "Bad Request", "text/plain; charset=utf-8", []).ConfigureAwait(false);
            return;
        }
        while (_sharedDashboards.Count >= 32)
        {
            string? first = _sharedDashboards.Keys.FirstOrDefault();
            if (first is not null) _sharedDashboards.TryRemove(first, out _);
            else break;
        }
        string id = Guid.NewGuid().ToString("N")[..10];
        _sharedDashboards[id] = body;
        try { File.WriteAllText(Path.Combine(_dashStoreDir, $"{id}.apexdash"), body, Encoding.UTF8); } catch { }

        if (req.Path.Equals("/api/dash/push", StringComparison.OrdinalIgnoreCase))
        {
            string pushEnvelope = $"{{\"v\":1,\"type\":\"dash_push\",\"profile\":{body}}}";
            _ = BroadcastTelemetryJsonAsync(pushEnvelope);
        }

        string json = $"{{\"id\":\"{id}\",\"url\":\"/api/dash/{id}\"}}";
        await WriteHttpResponseAsync(stream, 200, "OK", "application/json; charset=utf-8", Encoding.UTF8.GetBytes(json)).ConfigureAwait(false);
    }

    private async Task HandleGetDashAsync(NetworkStream stream, string id)
    {
        string cleanId = id.Trim('/');
        if (!ValidDashIdRegex().IsMatch(cleanId))
        {
            await WriteHttpResponseAsync(stream, 400, "Bad Request", "text/plain; charset=utf-8", []).ConfigureAwait(false);
            return;
        }
        if (!_sharedDashboards.TryGetValue(cleanId, out string? body))
        {
            string diskPath = Path.Combine(_dashStoreDir, $"{cleanId}.apexdash");
            if (File.Exists(diskPath))
            {
                try { body = File.ReadAllText(diskPath, Encoding.UTF8); _sharedDashboards[cleanId] = body; } catch { }
            }
        }
        if (body is null)
        {
            await WriteHttpResponseAsync(stream, 404, "Not Found", "text/plain; charset=utf-8", []).ConfigureAwait(false);
            return;
        }
        await WriteHttpResponseAsync(stream, 200, "OK", "application/json; charset=utf-8", Encoding.UTF8.GetBytes(body)).ConfigureAwait(false);
    }

    private sealed record ParsedHttpRequest(
        string Method,
        string Path,
        Dictionary<string, string> Headers,
        long ContentLength,
        byte[] InitialBodyBytes
    );

    private static async Task<ParsedHttpRequest?> ReadHttpRequestHeadersAsync(NetworkStream stream, CancellationToken ct)
    {
        byte[] buf = new byte[16384];
        int total = 0;
        int headerEnd = -1;
        while (total < buf.Length)
        {
            int n = await stream.ReadAsync(buf.AsMemory(total, buf.Length - total), ct).ConfigureAwait(false);
            if (n <= 0) return null;
            total += n;
            headerEnd = FindHeaderTerminator(buf, total);
            if (headerEnd >= 0) break;
        }
        if (headerEnd < 0) return null;

        string headerText = Encoding.ASCII.GetString(buf, 0, headerEnd);
        string[] lines = headerText.Split("\r\n", StringSplitOptions.RemoveEmptyEntries);
        if (lines.Length == 0) return null;
        string[] parts = lines[0].Split(' ');
        if (parts.Length < 2) return null;

        string method = parts[0].Trim();
        string rawTarget = parts[1].Trim();
        int qIdx = rawTarget.IndexOf('?');
        string path = qIdx >= 0 ? rawTarget[..qIdx] : rawTarget;

        var headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        for (int i = 1; i < lines.Length; i++)
        {
            int colon = lines[i].IndexOf(':');
            if (colon <= 0) continue;
            string k = lines[i][..colon].Trim().ToLowerInvariant();
            string v = lines[i][(colon + 1)..].Trim();
            headers[k] = v;
        }

        long contentLength = 0;
        if (headers.TryGetValue("content-length", out string? clStr))
            long.TryParse(clStr, out contentLength);

        int bodyStart = headerEnd + 4;
        byte[] initialBody = total > bodyStart ? buf[bodyStart..total] : [];
        return new ParsedHttpRequest(method, path, headers, contentLength, initialBody);
    }

    private static int FindHeaderTerminator(byte[] buf, int len)
    {
        for (int i = 0; i <= len - 4; i++)
        {
            if (buf[i] == '\r' && buf[i + 1] == '\n' && buf[i + 2] == '\r' && buf[i + 3] == '\n')
                return i;
        }
        return -1;
    }

    private static async Task<string> ReadHttpBodyAsync(NetworkStream stream, ParsedHttpRequest req, int maxBytes, CancellationToken ct)
    {
        int expected = (int)Math.Clamp(req.ContentLength, 0, maxBytes);
        if (expected == 0) return string.Empty;
        using var ms = new MemoryStream(expected);
        int take = Math.Min(req.InitialBodyBytes.Length, expected);
        if (take > 0) ms.Write(req.InitialBodyBytes, 0, take);
        byte[] tmp = new byte[8192];
        while (ms.Length < expected)
        {
            int toRead = (int)Math.Min(tmp.Length, expected - ms.Length);
            int n = await stream.ReadAsync(tmp.AsMemory(0, toRead), ct).ConfigureAwait(false);
            if (n <= 0) break;
            ms.Write(tmp, 0, n);
        }
        return Encoding.UTF8.GetString(ms.ToArray());
    }

    private static async Task WriteHttpResponseAsync(NetworkStream stream, int statusCode, string reason, string contentType, byte[] body)
    {
        string headers =
            $"HTTP/1.1 {statusCode} {reason}\r\n" +
            $"Content-Type: {contentType}\r\n" +
            $"Content-Length: {body.Length}\r\n" +
            "Access-Control-Allow-Origin: *\r\n" +
            "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n" +
            "Access-Control-Allow-Headers: Content-Type\r\n" +
            "Connection: close\r\n\r\n";
        byte[] headerBytes = Encoding.ASCII.GetBytes(headers);
        await stream.WriteAsync(headerBytes).ConfigureAwait(false);
        if (body.Length > 0)
            await stream.WriteAsync(body).ConfigureAwait(false);
        await stream.FlushAsync().ConfigureAwait(false);
    }

    private static void SafeStop(TcpListener listener)
    {
        try { listener.Stop(); } catch { }
    }

    public void Dispose() => Stop();
}
