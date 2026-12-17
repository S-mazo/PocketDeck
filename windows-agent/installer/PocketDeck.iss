#define ProductName "PocketDeck"
#define ProductVersion "1.7.0"
#define ProductId "{{F0E2CA84-357A-48BE-98D4-6375FB85734F}"
#define StartupValue "PocketDeckAgent"

[Setup]
AppId={#ProductId}
AppName={#ProductName}
AppVersion={#ProductVersion}
AppPublisher=S-mazo
DefaultDirName={localappdata}\Programs\PocketDeck
DefaultGroupName=PocketDeck
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
DisableProgramGroupPage=yes
WizardStyle=modern
SetupIconFile=..\assets\pocketdeck.ico
UninstallDisplayIcon={app}\pocketdeck-agent.exe
LicenseFile=..\..\LICENSE
OutputDir=..\target\installer
OutputBaseFilename=PocketDeck-Windows-Setup
Compression=lzma2
SolidCompression=yes
CloseApplications=yes

[Languages]
Name: "spanish"; MessagesFile: "compiler:Languages\Spanish.isl"

[Tasks]
Name: "autostart"; Description: "Iniciar PocketDeck con Windows"; Flags: unchecked
Name: "desktopicon"; Description: "Crear un acceso directo en el escritorio"; Flags: unchecked

[Files]
Source: "..\target\release\pocketdeck-agent.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\..\LICENSE"; DestDir: "{app}\licenses"; Flags: ignoreversion
Source: "..\..\THIRD_PARTY.md"; DestDir: "{app}\licenses"; Flags: ignoreversion
Source: "..\..\third-party\licenses\fonts\*.txt"; DestDir: "{app}\licenses\fonts"; Flags: ignoreversion

[Icons]
Name: "{group}\PocketDeck"; Filename: "{app}\pocketdeck-agent.exe"
Name: "{group}\Reparar PocketDeck"; Filename: "{app}\PocketDeck-Setup.exe"; Parameters: "/REPAIR=1"
Name: "{group}\Desinstalar PocketDeck"; Filename: "{uninstallexe}"
Name: "{autodesktop}\PocketDeck"; Filename: "{app}\pocketdeck-agent.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "{#StartupValue}"; ValueData: """{app}\pocketdeck-agent.exe"" --logon"; Flags: uninsdeletevalue; Tasks: autostart
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueName: "{#StartupValue}"; Flags: deletevalue; Check: not WizardIsTaskSelected('autostart')

[Run]
Filename: "{app}\pocketdeck-agent.exe"; Description: "Abrir PocketDeck"; Flags: nowait postinstall skipifsilent unchecked

[UninstallDelete]
Type: files; Name: "{app}\PocketDeck-Setup.exe"

[Code]
procedure CurStepChanged(CurStep: TSetupStep);
var
  InstallerPath: String;
begin
  if CurStep = ssPostInstall then begin
    InstallerPath := ExpandConstant('{app}\PocketDeck-Setup.exe');
    if CompareText(ExpandConstant('{srcexe}'), InstallerPath) <> 0 then
      if not FileCopy(ExpandConstant('{srcexe}'), InstallerPath, False) then
        MsgBox('No se pudo guardar el instalador para reparar PocketDeck. Conserva el instalador descargado.', mbInformation, MB_OK);
  end;
end;
