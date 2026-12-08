using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Security.Principal;

namespace ApexDrive.Windows.Input;

public sealed record ForegroundProcessInfo(
    string ProcessName,
    int ProcessId,
    bool IsTargetElevated,
    bool IsCompanionElevated
)
{
    public bool HasUipiBlockedElevationMismatch => IsTargetElevated && !IsCompanionElevated;
}

/// <summary>
/// Watches the active Windows foreground window so keys are ONLY injected when ETS2 (or a configured target) is focused.
/// Also flags Windows UIPI elevation mismatches (target running as Admin while companion is standard user).
/// </summary>
public static class ForegroundWindowWatcher
{
    public static ForegroundProcessInfo GetForegroundProcess()
    {
        bool companionElevated = IsCurrentProcessElevated();
        IntPtr hwnd = GetForegroundWindow();
        if (hwnd == IntPtr.Zero)
        {
            return new ForegroundProcessInfo("", 0, false, companionElevated);
        }

        _ = GetWindowThreadProcessId(hwnd, out uint pid);
        if (pid == 0)
        {
            return new ForegroundProcessInfo("", 0, false, companionElevated);
        }

        try
        {
            using var proc = Process.GetProcessById((int)pid);
            bool targetElevated = IsProcessElevated(proc);
            return new ForegroundProcessInfo(proc.ProcessName, proc.Id, targetElevated, companionElevated);
        }
        catch
        {
            // AccessDenied on Process handle typically means the target window is running elevated (Admin)
            return new ForegroundProcessInfo("unknown_elevated", (int)pid, true, companionElevated);
        }
    }

    public static bool IsCurrentProcessElevated()
    {
        using var identity = WindowsIdentity.GetCurrent();
        var principal = new WindowsPrincipal(identity);
        return principal.IsInRole(WindowsBuiltInRole.Administrator);
    }

    private static bool IsProcessElevated(Process process)
    {
        try
        {
            if (!OpenProcessToken(process.Handle, 0x0008 /* TOKEN_QUERY */, out IntPtr token))
            {
                return true;
            }
            try
            {
                int size = Marshal.SizeOf<int>();
                IntPtr ptr = Marshal.AllocHGlobal(size);
                try
                {
                    if (GetTokenInformation(token, 20 /* TokenElevation */, ptr, size, out _))
                    {
                        return Marshal.ReadInt32(ptr) != 0;
                    }
                }
                finally
                {
                    Marshal.FreeHGlobal(ptr);
                }
            }
            finally
            {
                CloseHandle(token);
            }
        }
        catch
        {
            return true;
        }
        return false;
    }

    [DllImport("user32.dll")]
    private static extern IntPtr GetForegroundWindow();

    [DllImport("user32.dll")]
    private static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);

    [DllImport("advapi32.dll", SetLastError = true)]
    private static extern bool OpenProcessToken(IntPtr ProcessHandle, uint DesiredAccess, out IntPtr TokenHandle);

    [DllImport("advapi32.dll", SetLastError = true)]
    private static extern bool GetTokenInformation(IntPtr TokenHandle, int TokenInformationClass, IntPtr TokenInformation, int TokenInformationLength, out int ReturnLength);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool CloseHandle(IntPtr hObject);
}
