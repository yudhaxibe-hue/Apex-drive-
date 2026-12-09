using System.Runtime.InteropServices;
using ApexDrive.Core.Keymap;

namespace ApexDrive.Windows.Input;

/// <summary>
/// Win32 SendInput hardware scan-code injector (KEYEVENTF_SCANCODE).
/// Avoids virtual-key injection which DirectInput/ETS2 can ignore.
/// </summary>
public sealed class SendInputInjector : IScanCodeInjector
{
    private const uint InputMouse = 0;
    private const uint InputKeyboard = 1;
    private const uint KeyEventFExtendedKey = 0x0001;
    private const uint KeyEventFKeyUp = 0x0002;
    private const uint KeyEventFScanCode = 0x0008;
    private const uint MouseEventFMove = 0x0001;
    private const uint MouseEventFLeftDown = 0x0002;
    private const uint MouseEventFLeftUp = 0x0004;
    private const uint MouseEventFRightDown = 0x0008;
    private const uint MouseEventFRightUp = 0x0010;
    private const uint MouseEventFMiddleDown = 0x0020;
    private const uint MouseEventFMiddleUp = 0x0040;
    private const uint MouseEventFWheel = 0x0800;
    private const uint MouseEventFHWheel = 0x1000;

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

    public void MoveMouseRelative(double dx, double dy)
    {
        int ix = (int)Math.Round(dx);
        int iy = (int)Math.Round(dy);
        if (ix == 0 && iy == 0) return;
        SendMouseInput(ix, iy, 0, MouseEventFMove);
    }

    public void MouseClick(string button, string action)
    {
        (uint downFlag, uint upFlag) = button switch
        {
            "right" => (MouseEventFRightDown, MouseEventFRightUp),
            "middle" => (MouseEventFMiddleDown, MouseEventFMiddleUp),
            _ => (MouseEventFLeftDown, MouseEventFLeftUp)
        };

        switch (action)
        {
            case "press":
                SendMouseInput(0, 0, 0, downFlag);
                KeyEventLogged?.Invoke($"MOUSE DOWN {button}");
                break;
            case "release":
                SendMouseInput(0, 0, 0, upFlag);
                KeyEventLogged?.Invoke($"MOUSE UP {button}");
                break;
            default:
                SendMouseInput(0, 0, 0, downFlag);
                _ = Task.Run(async () =>
                {
                    await Task.Delay(25).ConfigureAwait(false);
                    SendMouseInput(0, 0, 0, upFlag);
                });
                KeyEventLogged?.Invoke($"MOUSE TAP {button}");
                break;
        }
    }

    public void MouseScroll(double dx, double dy)
    {
        if (Math.Abs(dy) > 0.001)
        {
            int wheelDelta = Math.Clamp((int)Math.Round(dy * 120.0), -1200, 1200);
            if (wheelDelta == 0) wheelDelta = dy > 0 ? 120 : -120;
            SendMouseInput(0, 0, unchecked((uint)wheelDelta), MouseEventFWheel);
        }
        if (Math.Abs(dx) > 0.001)
        {
            int hWheelDelta = Math.Clamp((int)Math.Round(dx * 120.0), -1200, 1200);
            if (hWheelDelta == 0) hWheelDelta = dx > 0 ? 120 : -120;
            SendMouseInput(0, 0, unchecked((uint)hWheelDelta), MouseEventFHWheel);
        }
    }

    private static void SendMouseInput(int dx, int dy, uint mouseData, uint flags)
    {
        var input = new INPUT
        {
            type = InputMouse,
            U = new InputUnion
            {
                mi = new MOUSEINPUT
                {
                    dx = dx,
                    dy = dy,
                    mouseData = mouseData,
                    dwFlags = flags,
                    time = 0,
                    dwExtraInfo = IntPtr.Zero
                }
            }
        };

        _ = SendInput(1, [input], Marshal.SizeOf<INPUT>());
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
