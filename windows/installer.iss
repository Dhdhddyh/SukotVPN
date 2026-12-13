; The Windows installer: installs the app together with its tunnel core (xray.exe, wintun.dll
; and the geo files), a Start Menu entry and an uninstaller. Built by
; .github/workflows/release.yml:
;   ISCC.exe /DAppVersion=2.8.0 windows\installer.iss
#define AppName "Sukot"
#define AppPublisher "Dhdhddyh"
#define AppUrl "https://github.com/Dhdhddyh/SukotVPN"
#ifndef AppVersion
  #define AppVersion "0.0.0"
#endif
; Prepared by the workflow: the Flutter bundle (build\windows\x64\runner\Release) plus the
; tunnel core, which the installer puts next to Sukot.exe.
#define BundleDir "..\dist\bundle"

[Setup]
; Keep this AppId: Windows uses it to update an installed copy instead of adding another.
AppId={{AFC92F1A-40BA-4C26-BFC0-DAB8869749F1}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL={#AppUrl}
AppSupportURL={#AppUrl}
AppUpdatesURL={#AppUrl}/releases
DefaultDirName={autopf}\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
; A whole-system tunnel needs administrator rights: the installer needs them to write to
; Program Files, and the app asks Windows for them itself at launch.
PrivilegesRequired=admin
LicenseFile=..\LICENSE
OutputDir=..\dist
OutputBaseFilename=sukot-{#AppVersion}-windows-x64-setup
SetupIconFile=runner\resources\app_icon.ico
UninstallDisplayIcon={app}\{#AppName}.exe
Compression=lzma2/max
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#BundleDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\{#AppName}.exe"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppName}.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\{#AppName}.exe"; Description: "{cm:LaunchProgram,{#AppName}}"; Flags: nowait postinstall skipifsilent
