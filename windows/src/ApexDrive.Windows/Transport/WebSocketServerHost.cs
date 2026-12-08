using System.Collections.Concurrent;
using System.IO;
using System.Net;
using System.Net.WebSockets;
using System.Text;

namespace ApexDrive.Windows.Transport;

/// <summary>
/// Lightweight built-in WebSocket + static HTTP server for Windows:
/// - ws://+:53536/  (56-byte APEX binary driving stream + 12-byte ACK1 reply)
/// - ws://+:53537/  (30 Hz telemetry JSON out + button-box events/ACKs in)
/// - http://+:5173/ (serves web/dist mobile cockpit & dashboard)
/// </summary>
public sealed class WebSocketServerHost : IDisposable
{
    private readonly HttpListener _wsDrivingListener = new();
    private readonly HttpListener _wsTelemetryListener = new();
    private readonly HttpListener _httpStaticListener = new();
    private readonly ConcurrentDictionary<Guid, WebSocket> _telemetryClients = new();
    private readonly ConcurrentDictionary<string, string> _sharedDashboards = new();
    private readonly string _staticRoot;
    private CancellationTokenSource? _cts;

    public event Action<byte[], string, Func<byte[], Task>>? BinaryDrivingMessageReceived;
    public event Action<string, string, Func<string, Task>>? TelemetryButtonMessageReceived;
    public event Action? TelemetryClientConnected;

    public int TelemetryClientCount => _telemetryClients.Count;

    public WebSocketServerHost(string staticRoot)
    {
        _staticRoot = staticRoot;
        _wsDrivingListener.Prefixes.Add("http://+:53536/");
        _wsTelemetryListener.Prefixes.Add("http://+:53537/");
        _httpStaticListener.Prefixes.Add("http://+:5173/");
    }

    public void Start()
    {
        Stop();
        _cts = new CancellationTokenSource();

        _wsDrivingListener.Start();
        _wsTelemetryListener.Start();
        if (Directory.Exists(_staticRoot))
        {
            _httpStaticListener.Start();
            _ = AcceptStaticLoopAsync(_cts.Token);
        }

        _ = AcceptWsLoopAsync(_wsDrivingListener, isDriving: true, _cts.Token);
        _ = AcceptWsLoopAsync(_wsTelemetryListener, isDriving: false, _cts.Token);
    }

    public void Stop()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;

        foreach (var (_, ws) in _telemetryClients)
        {
            try { ws.Abort(); ws.Dispose(); } catch { }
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
        foreach (var (id, ws) in _telemetryClients)
        {
            if (ws.State != WebSocketState.Open)
            {
                _telemetryClients.TryRemove(id, out _);
                continue;
            }
            try
            {
                await ws.SendAsync(bytes, WebSocketMessageType.Text, true, CancellationToken.None).ConfigureAwait(false);
            }
            catch
            {
                _telemetryClients.TryRemove(id, out _);
            }
        }
    }

    private async Task AcceptWsLoopAsync(HttpListener listener, bool isDriving, CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && listener.IsListening)
        {
            try
            {
                var ctx = await listener.GetContextAsync().ConfigureAwait(false);
                if (!ctx.Request.IsWebSocketRequest)
                {
                    ctx.Response.StatusCode = 400;
                    ctx.Response.Close();
                    continue;
                }

                var wsCtx = await ctx.AcceptWebSocketAsync(null).ConfigureAwait(false);
                string remoteIp = ctx.Request.RemoteEndPoint?.Address.ToString() ?? "127.0.0.1";
                _ = HandleWebSocketClientAsync(wsCtx.WebSocket, remoteIp, isDriving, ct);
            }
            catch (OperationCanceledException) { break; }
            catch (HttpListenerException) { break; }
            catch { }
        }
    }

    private async Task HandleWebSocketClientAsync(WebSocket ws, string remoteIp, bool isDriving, CancellationToken ct)
    {
        var id = Guid.NewGuid();
        if (!isDriving)
        {
            _telemetryClients[id] = ws;
            TelemetryClientConnected?.Invoke();
        }

        byte[] buffer = new byte[4096];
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
                        if (ws.State == WebSocketState.Open)
                            await ws.SendAsync(ack, WebSocketMessageType.Binary, true, CancellationToken.None).ConfigureAwait(false);
                    });
                }
                else if (!isDriving && result.MessageType == WebSocketMessageType.Text)
                {
                    string text = Encoding.UTF8.GetString(buffer, 0, result.Count);
                    TelemetryButtonMessageReceived?.Invoke(text, remoteIp, async reply =>
                    {
                        if (ws.State == WebSocketState.Open)
                            await ws.SendAsync(Encoding.UTF8.GetBytes(reply), WebSocketMessageType.Text, true, CancellationToken.None).ConfigureAwait(false);
                    });
                }
            }
        }
        catch { }
        finally
        {
            _telemetryClients.TryRemove(id, out _);
            try { ws.Dispose(); } catch { }
        }
    }

    private async Task AcceptStaticLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _httpStaticListener.IsListening)
        {
            try
            {
                var ctx = await _httpStaticListener.GetContextAsync().ConfigureAwait(false);
                _ = Task.Run(() => ServeStaticFile(ctx), ct);
            }
            catch { break; }
        }
    }

    private void ServeStaticFile(HttpListenerContext ctx)
    {
        try
        {
            string rawPath = ctx.Request.Url?.AbsolutePath ?? "/";
            if (rawPath.Equals("/api/dash", StringComparison.OrdinalIgnoreCase) &&
                ctx.Request.HttpMethod.Equals("POST", StringComparison.OrdinalIgnoreCase))
            {
                HandlePublishDash(ctx);
                return;
            }
            if (rawPath.StartsWith("/api/dash/", StringComparison.OrdinalIgnoreCase) &&
                ctx.Request.HttpMethod.Equals("GET", StringComparison.OrdinalIgnoreCase))
            {
                HandleGetDash(ctx, rawPath.Substring("/api/dash/".Length));
                return;
            }

            string rel = rawPath.TrimStart('/');
            if (string.IsNullOrEmpty(rel)) rel = "index.html";
            string full = Path.GetFullPath(Path.Combine(_staticRoot, rel));
            if (!full.StartsWith(Path.GetFullPath(_staticRoot), StringComparison.OrdinalIgnoreCase) || !File.Exists(full))
            {
                ctx.Response.StatusCode = 404;
                ctx.Response.Close();
                return;
            }

            ctx.Response.ContentType = Path.GetExtension(full).ToLowerInvariant() switch
            {
                ".html" => "text/html; charset=utf-8",
                ".js" or ".mjs" => "application/javascript; charset=utf-8",
                ".css" => "text/css; charset=utf-8",
                ".json" => "application/json; charset=utf-8",
                ".svg" => "image/svg+xml",
                ".png" => "image/png",
                _ => "application/octet-stream"
            };
            ctx.Response.Headers.Add("Access-Control-Allow-Origin", "*");
            byte[] data = File.ReadAllBytes(full);
            ctx.Response.ContentLength64 = data.Length;
            ctx.Response.OutputStream.Write(data, 0, data.Length);
            ctx.Response.Close();
        }
        catch
        {
            try { ctx.Response.Close(); } catch { }
        }
    }

    private void HandlePublishDash(HttpListenerContext ctx)
    {
        if (ctx.Request.ContentLength64 > 1_500_000)
        {
            ctx.Response.StatusCode = 413;
            ctx.Response.Close();
            return;
        }
        using var reader = new StreamReader(ctx.Request.InputStream, Encoding.UTF8);
        string body = reader.ReadToEnd();
        if (body.Length > 1_500_000 || string.IsNullOrWhiteSpace(body))
        {
            ctx.Response.StatusCode = 400;
            ctx.Response.Close();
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

        string json = $"{{\"id\":\"{id}\",\"url\":\"/api/dash/{id}\"}}";
        byte[] bytes = Encoding.UTF8.GetBytes(json);
        ctx.Response.ContentType = "application/json; charset=utf-8";
        ctx.Response.Headers.Add("Access-Control-Allow-Origin", "*");
        ctx.Response.ContentLength64 = bytes.Length;
        ctx.Response.OutputStream.Write(bytes, 0, bytes.Length);
        ctx.Response.Close();
    }

    private void HandleGetDash(HttpListenerContext ctx, string id)
    {
        if (!_sharedDashboards.TryGetValue(id.Trim('/'), out string? body))
        {
            ctx.Response.StatusCode = 404;
            ctx.Response.Close();
            return;
        }
        byte[] bytes = Encoding.UTF8.GetBytes(body);
        ctx.Response.ContentType = "application/json; charset=utf-8";
        ctx.Response.Headers.Add("Access-Control-Allow-Origin", "*");
        ctx.Response.ContentLength64 = bytes.Length;
        ctx.Response.OutputStream.Write(bytes, 0, bytes.Length);
        ctx.Response.Close();
    }

    private static void SafeStop(HttpListener listener)
    {
        try { if (listener.IsListening) listener.Stop(); } catch { }
    }

    public void Dispose() => Stop();
}
