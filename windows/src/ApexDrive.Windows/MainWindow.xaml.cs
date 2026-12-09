using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media.Imaging;
using QRCoder;

namespace ApexDrive.Windows;

public partial class MainWindow : Window
{
    private readonly CompanionCoordinator _coordinator = new();

    public MainWindow()
    {
        InitializeComponent();
        _coordinator.StateUpdated += OnStateUpdated;
        _coordinator.LogAdded += OnLogAdded;

        Loaded += (_, _) =>
        {
            _coordinator.Start();
            RenderUrlsAndQr();
        };
        Closed += (_, _) => _coordinator.Dispose();
    }

    private void RenderUrlsAndQr()
    {
        string[] ips = CompanionCoordinator.DiscoverLocalLanAddresses();
        string ipsCsv = Uri.EscapeDataString(string.Join(",", ips));
        string pairUri = $"apexdrive://pair?ips={ipsCsv}&udp=53535&ws=53536&tel=53537&http=5173&plat=windows&name={Uri.EscapeDataString(Environment.MachineName)}";
        TxtLanUrls.Text = string.Join("  |  ", ips.Select(ip => $"http://{ip}:5173"));

        using var gen = new QRCodeGenerator();
        using var data = gen.CreateQrCode(pairUri, QRCodeGenerator.ECCLevel.M);
        var png = new PngByteQRCode(data);
        byte[] bytes = png.GetGraphic(8);
        using var ms = new MemoryStream(bytes);
        var bmp = new BitmapImage();
        bmp.BeginInit();
        bmp.StreamSource = ms;
        bmp.CacheOption = BitmapCacheOption.OnLoad;
        bmp.EndInit();
        bmp.Freeze();
        ImgQr.Source = bmp;
    }

    private void OnStateUpdated(CompanionStateView view)
    {
        Dispatcher.BeginInvoke(() =>
        {
            TxtStatusLine.Text = $"{view.ActiveMode} • Profile: {view.MatchedProfile} • Dashboard clients: {view.TelemetryClients}";
            TxtElevationWarn.Text = view.ElevationWarning;
            TxtTelemetryInfo.Text = $"Telemetry: {view.TelemetryStatus}";
            TxtAdapterInfo.Text = $"Adapter: {view.AdapterStatus}";
            TxtForegroundInfo.Text = $"Foreground: {view.ForegroundProcess}";
            TxtRatePhone.Text = $"Phone: {view.PhoneIp} ({view.PacketRateHz:F1} Hz)";
            BarSteer.Value = view.Steering;
            BarAccel.Value = view.Accelerator;
            BarBrake.Value = view.Brake;
            TxtTruckSummary.Text = $"ETS2 Speed: {view.SpeedKmh:F0} km/h | Gear: {view.GearLabel}";
        });
    }

    private void OnLogAdded(string entry)
    {
        Dispatcher.BeginInvoke(() =>
        {
            LstLogs.Items.Insert(0, $"[{DateTime.Now:HH:mm:ss}] {entry}");
            while (LstLogs.Items.Count > 120)
            {
                LstLogs.Items.RemoveAt(LstLogs.Items.Count - 1);
            }
        });
    }

    private void BtnReleaseAll_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ReleaseAll("Manual Release All button");

    private void BtnEmergency_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ToggleEmergencyDisable();

    private void BtnResetSession_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ResetSession();

    private void ChkSimulator_Changed(object sender, RoutedEventArgs e) =>
        _coordinator.UseSimulator = ChkSimulator.IsChecked == true;

    private void CmbProfileMode_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (CmbProfileMode.SelectedItem is ComboBoxItem item && item.Tag is string tag)
        {
            _coordinator.ProfileOverride = tag;
        }
    }

    private void BtnVerifyControls_Click(object sender, RoutedEventArgs e)
    {
        string summary = _coordinator.VerifyAndAutoBindControlsSii();
        MessageBox.Show(this, summary, "ETS2 controls.sii Check", MessageBoxButton.OK, MessageBoxImage.Information);
    }
}
