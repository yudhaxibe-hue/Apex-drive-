using System.Net;
using System.Net.Sockets;
using ApexDrive.Core.Protocol;

namespace ApexDrive.Windows.Transport;

public sealed class UdpApexReceiver : IDisposable
{
    private readonly int _port;
    private UdpClient? _client;
    private CancellationTokenSource? _cts;

    public event Action<byte[], IPEndPoint, Func<byte[], Task>>? PacketReceived;

    public UdpApexReceiver(int port = 53535)
    {
        _port = port;
    }

    public void Start()
    {
        Stop();
        _client = new UdpClient(new IPEndPoint(IPAddress.Any, _port));
        _cts = new CancellationTokenSource();
        _ = ReceiveLoopAsync(_cts.Token);
    }

    public void Stop()
    {
        _cts?.Cancel();
        _cts?.Dispose();
        _cts = null;
        _client?.Dispose();
        _client = null;
    }

    private async Task ReceiveLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _client is not null)
        {
            try
            {
                var result = await _client.ReceiveAsync(ct).ConfigureAwait(false);
                var ep = result.RemoteEndPoint;
                PacketReceived?.Invoke(result.Buffer, ep, ackBytes => _client.SendAsync(ackBytes, ackBytes.Length, ep));
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch
            {
                await Task.Delay(10, ct).ConfigureAwait(false);
            }
        }
    }

    public void Dispose() => Stop();
}
