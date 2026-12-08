using System.Runtime.InteropServices;
using ApexDrive.Core.Keymap;

namespace ApexDrive.Windows.Input;

/// <summary>
/// Win32 SendInput hardware scan-code injector (KEYEVENTF_SCANCODE).
/// Avoids virtual-key injection which DirectInput/ETS2 can ignore.
/// </summary>
public sealed class SendInputInjector : IScanCodeInjector
{
    private const uint InputKeyboard = 1;
    private const uint KeyEventFExtendedKey = 0x0001;
    private const uint KeyEventFKeyUp = 0x0002;
    private const uint KeyEventFScanCode = 0x0008;

    private readonly object _gate = new();
    private readonly HashSet<(ushort ScanCode, bool Extended)> _heldKeys = [];

    public event Action<string>? KeyEventLogged;

    public IReadOnlyCollection<(ushort ScanCode, bool Extended)> HeldKeys
    {
        get { lock (_gate) return _heldKeys.ToArray(); }
    }

    public void KeyDown(ushort scanCode, bool extended, string label)
    {
        lock (_gate)
        {
            if (!_heldKeys.Add((scanCode, extended))) return;
            SendScanCode(scanCode, extended, keyUp: false);
        }
        KeyEventLogged?.Invoke($"DOWN {label} (0x{scanCode:X2}{(extended ? " EXT" : "")})");
    }

    public void KeyUp(ushort scanCode, bool extended, string label)
    {
        lock (_gate)
        {
            if (!_heldKeys.Remove((scanCode, extended))) return;
            SendScanCode(scanCode, extended, keyUp: true);
        }
        KeyEventLogged?.Invoke($"UP   {label} (0x{scanCode:X2}{(extended ? " EXT" : "")})");
    }

    public void Tap(ushort scanCode, bool extended, int holdMs, string label)
    {
        int clampedHold = Math.Clamp(holdMs, 20, 1200);
        SendScanCode(scanCode, extended, keyUp: false);
        KeyEventLogged?.Invoke($"TAP  {label} ({clampedHold} ms)");
        _ = Task.Run(async () =>
        {
            await Task.Delay(clampedHold).ConfigureAwait(false);
            SendScanCode(scanCode, extended, keyUp: true);
        });
    }

    public void ReleaseAll(string reason)
    {
        (ushort ScanCode, bool Extended)[] toRelease;
        lock (_gate)
        {
            toRelease = _heldKeys.ToArray();
            _heldKeys.Clear();
        }

        foreach (var (scan, ext) in toRelease)
        {
            SendScanCode(scan, ext, keyUp: true);
        }
        if (toRelease.Length > 0)
        {
            KeyEventLogged?.Invoke($"RELEASE ALL ({toRelease.Length} keys): {reason}");
        }
    }

    private static void SendScanCode(ushort scanCode, bool extended, bool keyUp)
    {
        uint flags = KeyEventFScanCode;
        if (extended) flags |= KeyEventFExtendedKey;
        if (keyUp) flags |= KeyEventFKeyUp;

        var input = new INPUT
        {
            type = InputKeyboard,
            U = new InputUnion
            {
                ki = new KEYBDINPUT
                {
                    wVk = 0,
                    wScan = scanCode,
                    dwFlags = flags,
                    time = 0,
                    dwExtraInfo = IntPtr.Zero
                }
            }
        };

        _ = SendInput(1, [input], Marshal.SizeOf<INPUT>());
    }

    [DllImport("user32.dll", SetLastError = true)]
    private static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

    [StructLayout(LayoutKind.Sequential)]
    private struct INPUT
    {
        public uint type;
        public InputUnion U;
    }

    [StructLayout(LayoutKind.Explicit)]
    private struct InputUnion
    {
        [FieldOffset(0)] public MOUSEINPUT mi;
        [FieldOffset(0)] public KEYBDINPUT ki;
        [FieldOffset(0)] public HARDWAREINPUT hi;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct KEYBDINPUT
    {
        public ushort wVk;
        public ushort wScan;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MOUSEINPUT
    {
        public int dx;
        public int dy;
        public uint mouseData;
        public uint dwFlags;
        public uint time;
        public IntPtr dwExtraInfo;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct HARDWAREINPUT
    {
        public uint uMsg;
        public ushort wParamL;
        public ushort wParamH;
    }
}
