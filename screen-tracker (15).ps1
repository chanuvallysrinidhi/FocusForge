$ErrorActionPreference = 'Stop'
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class FocusForgeNative {
 [StructLayout(LayoutKind.Sequential)] public struct LASTINPUTINFO { public uint cbSize; public uint dwTime; }
 [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
 [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);
 [DllImport("user32.dll")] public static extern bool GetLastInputInfo(ref LASTINPUTINFO input);
 public static uint IdleMilliseconds() {
  LASTINPUTINFO input = new LASTINPUTINFO(); input.cbSize = (uint)Marshal.SizeOf(input);
  GetLastInputInfo(ref input); return unchecked((uint)Environment.TickCount - input.dwTime);
 }
}
'@
while ($true) {
 Start-Sleep -Seconds 5
 [uint32]$foregroundProcessId = 0
 [void][FocusForgeNative]::GetWindowThreadProcessId([FocusForgeNative]::GetForegroundWindow(), [ref]$foregroundProcessId)
 $foreground = Get-Process -Id $foregroundProcessId -ErrorAction SilentlyContinue
 if ($foreground -and [FocusForgeNative]::IdleMilliseconds() -lt 60000) {
  [Console]::WriteLine($foreground.ProcessName + '|active')
 }
}
