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
Name: "sonarinfo"; Description: "Abrir la página oficial de SteelSeries Sonar al finalizar"; Flags: unchecked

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
Filename: "https://steelseries.com/gg/sonar"; Flags: shellexec skipifsilent; Tasks: sonarinfo

[UninstallDelete]
Type: files; Name: "{app}\PocketDeck-Setup.exe"

[Code]
procedure OpenSonarWebsite(Sender: TObject);
var
  ErrorCode: Integer;
begin
  ShellExec('open', 'https://steelseries.com/gg/sonar', '', '', SW_SHOWNORMAL, ewNoWait, ErrorCode);
end;

procedure InitializeWizard;
var
  SonarPage: TWizardPage;
  Description: TNewStaticText;
  Link: TNewStaticText;
begin
  SonarPage := CreateCustomPage(wpSelectDir, 'SteelSeries Sonar (opcional)',
    'Añade controles de audio por canal a PocketDeck');
  Description := TNewStaticText.Create(SonarPage);
  Description.Parent := SonarPage.Surface;
  Description.Left := 0;
  Description.Top := 0;
  Description.Width := SonarPage.SurfaceWidth;
  Description.Height := ScaleY(94);
  Description.AutoSize := False;
  Description.WordWrap := True;
  Description.Caption := 'Con SteelSeries Sonar activo, PocketDeck puede controlar por separado los canales Gaming, Chat, Media y Aux y, cuando esté disponible, sus salidas físicas.' + #13#10 + #13#10 +
    'Sonar es opcional y forma parte de SteelSeries GG. Sin Sonar, PocketDeck conserva los controles normales de audio de Windows.';
  Link := TNewStaticText.Create(SonarPage);
  Link.Parent := SonarPage.Surface;
  Link.Left := 0;
  Link.Top := ScaleY(112);
  Link.Caption := 'Conocer SteelSeries Sonar en su página oficial';
  Link.Font.Color := clBlue;
  Link.Font.Style := [fsUnderline];
  Link.Cursor := crHand;
  Link.OnClick := @OpenSonarWebsite;
end;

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
