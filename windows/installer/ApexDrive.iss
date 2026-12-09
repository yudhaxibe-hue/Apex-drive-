; Inno Setup Installer Script for ApexDrive Windows Companion (ETS2 + Analog Gamepad)
; Compiled in CI or locally via: ISCC.exe /DAppVersion=1.0.0 windows\installer\ApexDrive.iss

#ifndef AppVersion
  #define AppVersion "2.3.0"
#endif

#ifndef PublishDir
  #define PublishDir "..\publish\win-x64"
#endif

[Setup]
AppId={{8F9C3F1E-6C15-4D1B-9E8E-4A0D3D2B1002}
AppName=ApexDrive Companion
AppVersion={#AppVersion}
AppPublisher=Antigravity • ApexDrive
AppPublisherURL=https://github.com/yudhaxibe-hue/Apex-drive-
DefaultDirName={autopf}\ApexDrive
DefaultGroupName=ApexDrive Companion
AllowNoIcons=yes
OutputDir=..\..\dist\windows
OutputBaseFilename=ApexDrive-Windows-x64-Setup
SetupIconFile=..\src\ApexDrive.Windows\Assets\apexdrive.ico
UninstallDisplayIcon={app}\ApexDrive.Windows.exe
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "firewall"; Description: "Configure Windows Private Firewall rules (UDP 53535, TCP 53536/53537/5173)"; GroupDescription: "Network Setup:"

[Files]
Source: "{#PublishDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "..\scripts\setup-firewall.ps1"; DestDir: "{app}\scripts"; Flags: ignoreversion

[Icons]
Name: "{group}\ApexDrive Companion"; Filename: "{app}\ApexDrive.Windows.exe"
Name: "{group}\Setup Firewall Rules"; Filename: "powershell.exe"; Parameters: "-ExecutionPolicy Bypass -File ""{app}\scripts\setup-firewall.ps1"""
Name: "{group}\Uninstall ApexDrive"; Filename: "{uninstallexe}"
Name: "{autodesktop}\ApexDrive Companion"; Filename: "{app}\ApexDrive.Windows.exe"; Tasks: desktopicon

[Run]
Filename: "powershell.exe"; Parameters: "-NoProfile -ExecutionPolicy Bypass -File ""{app}\scripts\setup-firewall.ps1"""; Tasks: firewall; Flags: runhidden waituntilterminated; StatusMsg: "Adding Windows Firewall rules..."
Filename: "{app}\ApexDrive.Windows.exe"; Description: "{cm:LaunchProgram,ApexDrive Companion}"; Flags: nowait postinstall skipifsilent
