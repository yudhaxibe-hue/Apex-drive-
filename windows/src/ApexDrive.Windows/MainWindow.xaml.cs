using System.IO;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using QRCoder;

namespace ApexDrive.Windows;

public sealed record KeymapRowItem(
    string ActionId,
    string Group,
    string Label,
    string ControlsSiiMix,
    string Key,
    ushort ScanCode,
    bool Extended,
    string ScanCodeHex,
    string Mode
);

public partial class MainWindow : Window
{
    private readonly CompanionCoordinator _coordinator = new();
    private readonly Button[] _navButtons;
    private readonly UIElement[] _panels;
    private string? _pendingRebindActionId;
    private bool _isDarkTheme = true;

    public MainWindow()
    {
        InitializeComponent();

        _navButtons = [NavHome, NavMonitor, NavDetection, NavProfiles, NavKeymapping, NavConnection, NavSettings];
        _panels = [PanelHome, PanelMonitor, PanelDetection, PanelProfiles, PanelKeymapping, PanelConnection, PanelSettings];

        _coordinator.StateUpdated += OnStateUpdated;
        _coordinator.LogAdded += OnLogAdded;

        Loaded += (_, _) =>
        {
            _coordinator.Start();
            _coordinator.RefreshPluginStatus();
            RenderUrlsAndQr();
            LstProfiles.ItemsSource = _coordinator.Profiles;
            RefreshKeymapGrid();
            SelectTab(0);
        };
        Closed += (_, _) => _coordinator.Dispose();
        PreviewKeyDown += MainWindow_PreviewKeyDown;
    }

    private void SelectTab(int index)
    {
        for (int i = 0; i < _panels.Length; i++)
        {
            _panels[i].Visibility = i == index ? Visibility.Visible : Visibility.Collapsed;
            _navButtons[i].Background = i == index
                ? (Brush)Application.Current.Resources["BgInputBrush"]
                : Brushes.Transparent;
            _navButtons[i].Foreground = i == index
                ? (Brush)Application.Current.Resources["AccentBrush"]
                : (Brush)Application.Current.Resources["TextSecondaryBrush"];
        }
    }

    private void NavTab_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string tag && int.TryParse(tag, out int idx))
        {
            SelectTab(idx);
        }
    }

    private void ApplyTheme(bool isDark)
    {
        _isDarkTheme = isDark;
        var res = Application.Current.Resources;
        if (isDark)
        {
            res["BgWindowBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#0B0E14"));
            res["BgSidebarBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#10141D"));
            res["BgCardBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#141923"));
            res["BgInputBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#1A202C"));
            res["BorderSubtleBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#262E3D"));
            res["TextPrimaryBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#F0F4F8"));
            res["TextSecondaryBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#8E9BAE"));
            res["AccentBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#00E5FF"));
        }
        else
        {
            res["BgWindowBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#F4F6F9"));
            res["BgSidebarBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#E9EDF3"));
            res["BgCardBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#FFFFFF"));
            res["BgInputBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#EDF1F7"));
            res["BorderSubtleBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#D0D7E2"));
            res["TextPrimaryBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#111827"));
            res["TextSecondaryBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#4B5563"));
            res["AccentBrush"] = new SolidColorBrush((Color)ColorConverter.ConvertFromString("#0284C7"));
        }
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
            TxtSidebarStatus.Text = view.ActiveMode;
            DotConnStatus.Fill = view.IsEmergencyDisabled
                ? (Brush)Application.Current.Resources["DangerBrush"]
                : (view.IsReceiverRunning
                    ? (Brush)Application.Current.Resources["SuccessBrush"]
                    : (Brush)Application.Current.Resources["WarningBrush"]);

            BtnEmergency.Content = view.IsEmergencyDisabled ? "Resume Controller Output" : "Disable Controller Output";
            BtnEmergency.Background = view.IsEmergencyDisabled
                ? new SolidColorBrush((Color)ColorConverter.ConvertFromString("#1E6B3A"))
                : new SolidColorBrush((Color)ColorConverter.ConvertFromString("#8B1E2B"));
            BtnReceiverToggle.Content = view.IsReceiverRunning ? "Stop Receiver" : "Start Receiver";

            BannerElevation.Visibility = string.IsNullOrWhiteSpace(view.ElevationWarning) ? Visibility.Collapsed : Visibility.Visible;
            TxtElevationWarn.Text = view.ElevationWarning;

            // Home
            TxtHomePhone.Text = view.PhoneIp;
            TxtHomeRate.Text = $"{view.PacketRateHz:F1} Hz • Dashboard clients: {view.TelemetryClients}";
            TxtHomeSpeedGear.Text = $"Speed: {view.SpeedKmh:F0} km/h | Gear: {view.GearLabel} | RPM: {view.Rpm:F0}";
            TxtHomeTelemetry.Text = view.TelemetryStatus;
            TxtHomePlugin.Text = view.PluginStatusSummary;
            BtnHomeInstallPlugin.Visibility = view.PluginInstalled ? Visibility.Collapsed : Visibility.Visible;
            TxtHomeProfile.Text = view.MatchedProfile;
            TxtHomeForeground.Text = $"Foreground: {view.ForegroundProcess}";
            TxtHomeAdapter.Text = view.AdapterStatus;

            // Input Monitor
            WheelRotateTransform.Angle = Math.Clamp(view.Steering, -1f, 1f) * 135.0;
            TxtMonitorSteer.Text = $"{view.Steering:F2}";
            BarAccel.Value = view.Accelerator;
            BarBrake.Value = view.Brake;
            string gearShort = view.CurrentGearByte switch { 0 => "P", 1 => "R", 2 => "N", _ => "D" };
            TxtTileGear.Text = $"GEAR: {gearShort}";
            TxtTileHandbrake.Text = $"E-BRAKE: {(view.HandbrakeEngaged ? "ON" : "OFF")}";
            TxtTileLights.Text = $"LIGHTS: {(view.HeadlightsOn ? "ON" : "OFF")}";
            TxtTileTurn.Text = $"TURN: {view.TurnIndicator.ToUpperInvariant()}";
            TxtTileHorn.Text = $"HORN: {(view.HornActive ? "ON" : "OFF")}";
            TxtMonitorMetrics.Text = $"Rate: {view.PacketRateHz:F1} Hz | Total: {view.TotalPackets} | Dropped: {view.DroppedPackets} | Inter-arrival: {view.InterArrivalMs:F1} ms";

            // Game Detection
            TxtDetectForeground.Text = $"Foreground: {view.ForegroundProcess}";
            TxtDetectProfile.Text = $"Matched Profile: {view.MatchedProfile}";
        });
    }

    private void OnLogAdded(string entry)
    {
        Dispatcher.BeginInvoke(() =>
        {
            LstLogs.Items.Insert(0, $"[{DateTime.Now:HH:mm:ss}] {entry}");
            while (LstLogs.Items.Count > 150)
            {
                LstLogs.Items.RemoveAt(LstLogs.Items.Count - 1);
            }
        });
    }

    private void RefreshKeymapGrid()
    {
        string search = (TxtKeySearch?.Text ?? "").Trim();
        string group = (CmbKeyGroup?.SelectedItem as ComboBoxItem)?.Tag as string ?? "all";

        var rows = _coordinator.Keymap.Actions
            .Where(kv => group == "all" || string.Equals(kv.Value.Group, group, StringComparison.OrdinalIgnoreCase))
            .Where(kv => string.IsNullOrEmpty(search) ||
                         kv.Key.Contains(search, StringComparison.OrdinalIgnoreCase) ||
                         kv.Value.Label.Contains(search, StringComparison.OrdinalIgnoreCase) ||
                         kv.Value.Key.Contains(search, StringComparison.OrdinalIgnoreCase) ||
                         kv.Value.ControlsSiiMix.Contains(search, StringComparison.OrdinalIgnoreCase))
            .Select(kv => new KeymapRowItem(
                ActionId: kv.Key,
                Group: kv.Value.Group,
                Label: kv.Value.Label,
                ControlsSiiMix: kv.Value.ControlsSiiMix,
                Key: kv.Value.Key,
                ScanCode: kv.Value.ScanCode,
                Extended: kv.Value.Extended,
                ScanCodeHex: $"0x{kv.Value.ScanCode:X2}{(kv.Value.Extended ? " EXT" : "")}",
                Mode: kv.Value.Mode))
            .ToList();

        GridKeymap.ItemsSource = rows;
    }

    private void KeymapFilter_Changed(object sender, EventArgs e)
    {
        if (IsLoaded) RefreshKeymapGrid();
    }

    private void BtnRebindKey_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string actionId)
        {
            _pendingRebindActionId = actionId;
            TxtKeyRebindPrompt.Text = $"Press any key for '{actionId}' (Esc to cancel)...";
        }
    }

    private void BtnTestKey_Click(object sender, RoutedEventArgs e)
    {
        if (sender is Button btn && btn.Tag is string actionId)
        {
            _coordinator.TestKeyBinding(actionId);
        }
    }

    private void BtnResetKeymap_Click(object sender, RoutedEventArgs e)
    {
        _coordinator.Keymap.ResetToDefaults();
        RefreshKeymapGrid();
        TxtKeyRebindPrompt.Text = "Keymap reset to 58 ETS2 defaults.";
    }

    private void MainWindow_PreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (_pendingRebindActionId is null) return;
        e.Handled = true;

        Key key = e.Key == Key.System ? e.SystemKey : e.Key;
        if (key == Key.Escape)
        {
            _pendingRebindActionId = null;
            TxtKeyRebindPrompt.Text = "Rebind cancelled.";
            return;
        }

        int vk = KeyInterop.VirtualKeyFromKey(key);
        uint mapped = MapVirtualKey((uint)vk, 0 /* MAPVK_VK_TO_VSC */);
        if (mapped == 0)
        {
            TxtKeyRebindPrompt.Text = $"Could not resolve scan code for {key}. Try another key.";
            return;
        }

        bool extended = key is Key.Insert or Key.Delete or Key.Home or Key.End or Key.PageUp or Key.PageDown
            or Key.Up or Key.Down or Key.Left or Key.Right or Key.RControlKey or Key.RMenu or Key.Divide;
        string keyName = key.ToString();

        if (_coordinator.Keymap.UpdateBinding(_pendingRebindActionId, keyName, (ushort)mapped, extended))
        {
            TxtKeyRebindPrompt.Text = $"Bound '{_pendingRebindActionId}' -> {keyName} (0x{mapped:X2}).";
            RefreshKeymapGrid();
        }
        _pendingRebindActionId = null;
    }

    private void BtnReleaseAll_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ReleaseAll("Manual Release All button");

    private void BtnEmergency_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ToggleEmergencyDisable();

    private void BtnReceiverToggle_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ToggleReceiver();

    private void BtnResetSession_Click(object sender, RoutedEventArgs e) =>
        _coordinator.ResetSession();

    private void ChkSimulator_Changed(object sender, RoutedEventArgs e) =>
        _coordinator.UseSimulator = ChkSimulator.IsChecked == true;

    private void ChkEstimate_Changed(object sender, RoutedEventArgs e)
    {
        if (IsLoaded) _coordinator.EstimateTelemetryFromController = ChkHomeEstimate.IsChecked == true;
    }

    private void CmbProfileMode_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (IsLoaded && CmbProfileMode.SelectedItem is ComboBoxItem item && item.Tag is string tag)
        {
            _coordinator.ProfileOverride = tag;
        }
    }

    private void CmbTransmissionMode_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (IsLoaded && CmbTransmissionMode.SelectedItem is ComboBoxItem item && item.Tag is string tag)
        {
            _coordinator.TransmissionMode = tag;
        }
    }

    private void CmbTheme_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (IsLoaded && CmbTheme.SelectedItem is ComboBoxItem item && item.Tag is string tag)
        {
            ApplyTheme(tag == "dark");
            SelectTab(6);
        }
    }

    private void BtnVerifyControls_Click(object sender, RoutedEventArgs e)
    {
        string summary = _coordinator.VerifyAndAutoBindControlsSii();
        MessageBox.Show(this, summary, "ETS2 controls.sii Check", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    private async void BtnInstallPlugin_Click(object sender, RoutedEventArgs e)
    {
        var (ok, msg) = await _coordinator.InstallEts2PluginAsync();
        MessageBox.Show(this, msg, "ETS2 scs-telemetry.dll Installer", MessageBoxButton.OK, ok ? MessageBoxImage.Information : MessageBoxImage.Warning);
    }

    private async void BtnEnableAdb_Click(object sender, RoutedEventArgs e)
    {
        TxtAdbStatus.Text = "Running adb reverse...";
        TxtAdbStatus.Text = await _coordinator.EnableUsbAdbLinkAsync();
    }

    [DllImport("user32.dll")]
    private static extern uint MapVirtualKey(uint uCode, uint uMapType);
}
