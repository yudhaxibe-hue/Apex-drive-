using System.Net;
using System.Net.Sockets;
using System.Reflection;
using System.Text;
using System.Text.Json;

namespace ApexDrive.Windows.Transport;

/// <summary>
/// Responds to LAN UDP broadcast probes on port 53538 ("APEX_DISCOVER_V1")
/// so mobile clients automatically detect Windows companions without manual IP entry.
/// </summary>
public sealed class UdpDiscoveryResponder : IDisposable
{
    private readonly int _discoveryPort;
    private readonly Func<string[]> _ipsProvider;
    private readonly string _hostId;
    private UdpClient? _udp;
    private CancellationTokenSource? _cts;

    public UdpDiscoveryResponder(Func<string[]> ipsProvider, int discoveryPort = 53538)
    {
        _ipsProvider = ipsProvider;
        _discoveryPort = discoveryPort;
        _hostId = Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(
            Encoding.UTF8.GetBytes($"win-{Environment.MachineName}")
        ))[..12].ToLowerInvariant();
    }

    public void Start()
    {
        Stop();
        try
        {
            _udp = new UdpClient(AddressFamily.InterNetwork);
            _udp.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _udp.Client.Bind(new IPEndPoint(IPAddress.Any, _discoveryPort));
            _udp.EnableBroadcast = true;
            _cts = new CancellationTokenSource();
            _ = ListenLoopAsync(_cts.Token);
        }
        catch
        {
            // Port busy should never crash companion startup
        }
    }

    public void Stop()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;
        _udp?.Dispose();
        _udp = null;
    }

    private async Task ListenLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _udp is not null)
        {
            try
            {
                var res = await _udp.ReceiveAsync(ct).ConfigureAwait(false);
                string msg = Encoding.UTF8.GetString(res.Buffer).Trim();
                if (!msg.StartsWith("APEX_DISCOVER", StringComparison.OrdinalIgnoreCase)) continue;

                var ips = _ipsProvider();
                string payload = JsonSerializer.Serialize(new
                {
                    v = 1,
                    type = "apex_host",
                    hostId = _hostId,
                    name = Environment.MachineName,
                    platform = "windows",
                    ips,
                    bestIp = ips.FirstOrDefault() ?? "127.0.0.1",
                    udpPort = 53535,
                    wsPort = 53536,
                    telemetryPort = 53537,
                    httpPort = 5173,
                    appVersion = GetAppVersion()
                });
                byte[] outBytes = Encoding.UTF8.GetBytes(payload);
                await _udp.SendAsync(outBytes, outBytes.Length, res.RemoteEndPoint).ConfigureAwait(false);
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch
            {
                await Task.Delay(25, ct).ConfigureAwait(false);
            }
        }
    }

    private static string GetAppVersion()
    {
        var asm = Assembly.GetEntryAssembly() ?? Assembly.GetExecutingAssembly();
        var info = asm.GetCustomAttribute<AssemblyInformationalVersionAttribute>()?.InformationalVersion;
        if (!string.IsNullOrWhiteSpace(info)) return info.Split('+')[0];
        return asm.GetName().Version?.ToString(3) ?? "2.0.1";
    }

    public void Dispose() => Stop();
}
