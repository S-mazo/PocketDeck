$ErrorActionPreference = 'Stop'
[Console]::InputEncoding = [Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
Add-Type -AssemblyName System.Windows.Forms,System.Drawing
[Windows.Forms.Application]::EnableVisualStyles()
function Color($hex) { [Drawing.ColorTranslator]::FromHtml($hex) }
$appearancePresets=[ordered]@{
  lavanda=@{label='Lavanda Studio'; shell='#10111A'; sidebar='#151624'; surface='#1B1D2C'; input='#141622'; border='#303247'; hover='#292B41'; accent='#C4B5FF'; tint='#31284A'}
  ocean=@{label='Océano'; shell='#0D1720'; sidebar='#12222E'; surface='#182A39'; input='#13212B'; border='#324A61'; hover='#253A4F'; accent='#8CD9FF'; tint='#204054'}
  forest=@{label='Bosque'; shell='#0E1916'; sidebar='#13251E'; surface='#1B2E26'; input='#14251C'; border='#335041'; hover='#293D33'; accent='#91EAB4'; tint='#244739'}
  ember=@{label='Brasa'; shell='#1D1313'; sidebar='#291C1A'; surface='#33231F'; input='#281A18'; border='#553930'; hover='#432F2A'; accent='#FFB387'; tint='#543426'}
  rose=@{label='Rosa Neón'; shell='#1C111B'; sidebar='#28192A'; surface='#332236'; input='#281A29'; border='#503552'; hover='#422B44'; accent='#FFADDB'; tint='#512C45'}
  graphite=@{label='Grafito'; shell='#111418'; sidebar='#181D23'; surface='#21262D'; input='#1A2027'; border='#3B414B'; hover='#303741'; accent='#D7DFEC'; tint='#333E4D'}
}
$appearancePath=Join-Path ([Environment]::GetFolderPath('ApplicationData')) 'PocketDeck\studio-appearance.json'
function Blend-Color($left,$right,[double]$ratio) {
  [Drawing.Color]::FromArgb(
    [int]($left.R+($right.R-$left.R)*$ratio),
    [int]($left.G+($right.G-$left.G)*$ratio),
    [int]($left.B+($right.B-$left.B)*$ratio)
  )
}
function Relative-Luminance($color) {
  $channels=foreach($channel in @($color.R,$color.G,$color.B)){
    $v=$channel/255.0
    if($v -le 0.04045){$v/12.92}else{[Math]::Pow(($v+0.055)/1.055,2.4)}
  }
  ($channels[0]*0.2126+$channels[1]*0.7152+$channels[2]*0.0722)
}
function Get-ThemePalette([string]$id,[string]$accentHex) {
  if(!$appearancePresets.Contains($id)){$id='lavanda'}
  $preset=$appearancePresets[$id]
  $result=@{}
  foreach($key in @('shell','sidebar','surface','input','border','hover')){$result[$key]=Color $preset[$key]}
  $accent=Color $preset.accent
  if($accentHex -match '^#[0-9a-fA-F]{6}$'){$accent=Color $accentHex}
  $minimum=(Relative-Luminance $result.surface)+0.05
  for($i=0;$i -lt 12 -and (((Relative-Luminance $accent)+0.05)/$minimum) -lt 4.5;$i++){
    $accent=Blend-Color $accent ([Drawing.Color]::White) 0.16
  }
  $result.accent=$accent
  $result.primary=$accent
  $result.accentDark=if($accentHex){Blend-Color $result.surface $accent 0.22}else{Color $preset.tint}
  $result.primaryHover=Blend-Color $accent ([Drawing.Color]::White) 0.25
  $result.text=Color '#F5F3FF'
  $result.muted=Color '#B2B3C9'
  $result.ink=if((Relative-Luminance $accent) -ge 0.179){[Drawing.Color]::Black}else{[Drawing.Color]::White}
  $result.positive=Color '#82E2BD'
  $result.warning=Color '#FFB5C0'
  $result
}
function Read-Appearance {
  $value=@{id='lavanda';accent=''}
  try {
    if(Test-Path -LiteralPath $appearancePath -PathType Leaf){
      $saved=[IO.File]::ReadAllText($appearancePath)|ConvertFrom-Json
      if($saved.id -and $appearancePresets.Contains([string]$saved.id)){$value.id=[string]$saved.id}
      if($saved.accent -match '^#[0-9a-fA-F]{6}$'){$value.accent=[string]$saved.accent}
    }
  } catch {}
  $value
}
function Save-Appearance($value) {
  $dir=[IO.Path]::GetDirectoryName($appearancePath)
  $null=[IO.Directory]::CreateDirectory($dir)
  $temp=Join-Path $dir ("studio-appearance."+[Guid]::NewGuid().ToString('N')+'.tmp')
  try {
    [IO.File]::WriteAllText($temp,($value|ConvertTo-Json -Compress),[Text.UTF8Encoding]::new($false))
    if([IO.File]::Exists($appearancePath)){[IO.File]::Replace($temp,$appearancePath,[NullString]::Value)}
    else{[IO.File]::Move($temp,$appearancePath)}
  } finally { if([IO.File]::Exists($temp)){[IO.File]::Delete($temp)} }
}
$appearance=Read-Appearance
$theme=Get-ThemePalette $appearance.id $appearance.accent
$fonts=@{
  body=[Drawing.Font]::new('Segoe UI',10)
  small=[Drawing.Font]::new('Segoe UI',9)
  strong=[Drawing.Font]::new('Segoe UI Semibold',10)
  card=[Drawing.Font]::new('Segoe UI Semibold',14)
  hero=[Drawing.Font]::new('Segoe UI Semibold',23)
}
function Primary($button) {
  $button.BackColor=$theme.primary
  $button.ForeColor=$theme.ink
  $button.FlatAppearance.MouseOverBackColor=$theme.primaryHover
  $button.FlatAppearance.MouseDownBackColor=$theme.accent
  $button.Font=$fonts.strong
}
$script:agentDisconnected=$false
$script:panelClosing=$false
function Call-Agent($request) {
  if($script:agentDisconnected){throw 'El agente ya no está disponible.'}
  $json=$request | ConvertTo-Json -Compress -Depth 5
  try {
    [Console]::WriteLine($json)
    $line=[Console]::ReadLine()
  } catch {
    $script:agentDisconnected=$true
    throw
  }
  if(-not $line){
    $script:agentDisconnected=$true
    throw 'El agente ya no está disponible.'
  }
  $reply = $line | ConvertFrom-Json
  if (-not $reply.ok) { throw $reply.error }
  $reply.data
}
function Rounded($control,[int]$r) {
  $control.Tag=$r
  $control.Add_SizeChanged({
    param($sender,$eventArgs)
    $radius=[int]$sender.Tag
    if($radius -lt 1 -or $sender.Width -lt $radius*2 -or $sender.Height -lt $radius*2){return}
    $w=$sender.Width
    $h=$sender.Height
    $d=$radius*2
    $path=[Drawing.Drawing2D.GraphicsPath]::new()
    try {
      $path.AddArc(0,0,$d,$d,180,90)
      $path.AddArc($w-$d,0,$d,$d,270,90)
      $path.AddArc($w-$d,$h-$d,$d,$d,0,90)
      $path.AddArc(0,$h-$d,$d,$d,90,90)
      $path.CloseFigure()
      $old=$sender.Region
      $sender.Region=[Drawing.Region]::new($path)
      if($old){$old.Dispose()}
    } finally {$path.Dispose()}
  })
  $control.Size=[Drawing.Size]::new($control.Width+1,$control.Height)
  $control.Size=[Drawing.Size]::new($control.Width-1,$control.Height)
}
function Put($parent,$type,$text,$x,$y,$w,$h) {
  $c = New-Object "Windows.Forms.$type"
  $c.Text=$text
  $c.Location=[Drawing.Point]::new($x,$y)
  $c.Size=[Drawing.Size]::new($w,$h)
  $c.ForeColor=$theme.text
  switch ($type) {
    'Label' { $c.BackColor=[Drawing.Color]::Transparent }
    'Panel' { $c.BackColor=$theme.surface }
    'TextBox' { $c.BackColor=$theme.input; $c.BorderStyle='None' }
    'ListBox' {
      $c.BackColor=$theme.input
      $c.BorderStyle='None'
      $c.IntegralHeight=$false
      $c.DrawMode='OwnerDrawFixed'
      $c.ItemHeight=31
      $c.Add_DrawItem({
        param($sender,$eventArgs)
        if($eventArgs.Index -lt 0){return}
        $on=($eventArgs.State -band [Windows.Forms.DrawItemState]::Selected) -ne 0
        $brush=[Drawing.SolidBrush]::new($(if($on){$theme.accentDark}else{$theme.input}))
        try {$eventArgs.Graphics.FillRectangle($brush,$eventArgs.Bounds)} finally {$brush.Dispose()}
        $b=$eventArgs.Bounds
        $rect=[Drawing.Rectangle]::new($b.X+11,$b.Y,$b.Width-22,$b.Height)
        $flags=[Windows.Forms.TextFormatFlags]'SingleLine,VerticalCenter,EndEllipsis,NoPrefix'
        [Windows.Forms.TextRenderer]::DrawText($eventArgs.Graphics,$sender.GetItemText($sender.Items[$eventArgs.Index]),$sender.Font,$rect,$(if($on){$theme.accent}else{$theme.text}),$flags)
        if(($eventArgs.State -band [Windows.Forms.DrawItemState]::Focus) -ne 0){$eventArgs.DrawFocusRectangle()}
      })
    }
    'ComboBox' { $c.BackColor=$theme.input; $c.FlatStyle='Flat' }
    'Button' {
      $c.BackColor=$theme.hover
      $c.FlatStyle='Flat'
      $c.UseVisualStyleBackColor=$false
      $c.FlatAppearance.BorderSize=0
      $c.FlatAppearance.BorderColor=$theme.border
      $c.FlatAppearance.MouseOverBackColor=$theme.border
      $c.Cursor=[Windows.Forms.Cursors]::Hand
      Rounded $c 7
    }
  }
  $parent.Controls.Add($c)
  $c
}
function Card($parent,$x,$y,$w,$h) {
  $box=Put $parent Panel '' $x $y $w $h
  Rounded $box 14
  $box
}
function CopyText($parent,$text,$x,$y,$w,$h) {
  $label=Put $parent Label $text $x $y $w $h
  $label.ForeColor=$theme.muted
  $label.Font=$fonts.small
  $label
}
function CardTitle($parent,$text,$x,$y,$w) {
  $label=Put $parent Label $text $x $y $w 29
  $label.Font=$fonts.card
  $label
}
function Field($parent,$x,$y,$w) {
  $well=Put $parent Panel '' $x $y $w 37
  $well.BackColor=$theme.input
  Rounded $well 7
  $field=Put $well TextBox '' 11 9 ($w-22) 21
  $well.Add_Click({ param($sender,$eventArgs); $null=$sender.Controls[0].Focus() })
  $field
}
function Notice($text) { $footer.ForeColor=$theme.positive; $footer.Text=$text }
function Show-Failure($exception) { $footer.ForeColor=$theme.warning; $footer.Text=$exception.Message }

$form=[Windows.Forms.Form]::new()
$form.Text='PocketDeck | Panel de Windows'
# The native window belongs to PocketDeck in the taskbar even when hosted by PowerShell.
try {
  Add-Type -TypeDefinition @"
using System.Runtime.InteropServices;
namespace PocketDeck {
  public static class ShellIdentity {
    [DllImport("shell32.dll", CharSet=CharSet.Unicode)]
    public static extern int SetCurrentProcessExplicitAppUserModelID(string appId);
  }
}
"@
  $null=[PocketDeck.ShellIdentity]::SetCurrentProcessExplicitAppUserModelID('PocketDeck.Studio')
} catch {}
try {
  if($env:POCKETDECK_ICON_B64){
    $studioIconSource=[IO.MemoryStream]::new([Convert]::FromBase64String($env:POCKETDECK_ICON_B64))
    $studioIcon=[Drawing.Icon]::new($studioIconSource)
    $form.Icon=$studioIcon
    $form.ShowIcon=$true
    $form.Add_Disposed({$studioIcon.Dispose();$studioIconSource.Dispose()})
  }
} catch {}
$form.ClientSize=[Drawing.Size]::new(930,624)
$form.BackColor=$theme.shell
$form.StartPosition='CenterScreen'
$form.FormBorderStyle='FixedSingle'
$form.MaximizeBox=$false
$form.Font=$fonts.body
$form.AutoScaleMode=[Windows.Forms.AutoScaleMode]::Dpi

$rail=Put $form Panel '' 0 0 202 624
$rail.BackColor=$theme.sidebar
$mark=Put $rail Panel '' 19 23 36 36
$mark.BackColor=$theme.accentDark
Rounded $mark 10
$mark.Add_Paint({
  param($sender,$eventArgs)
  $brush=[Drawing.SolidBrush]::new($theme.accent)
  try {
    $span=[Math]::Min($sender.Width,$sender.Height)
    $unit=[int]($span/5.5)
    $pad=[int](($span-($unit*3))/2)
    $eventArgs.Graphics.FillRectangle($brush,$pad,$pad,$unit,$unit)
    $eventArgs.Graphics.FillRectangle($brush,$pad+$unit*2,$pad,$unit,$unit)
    $eventArgs.Graphics.FillRectangle($brush,$pad,$pad+$unit*2,$unit,$unit)
    $eventArgs.Graphics.FillRectangle($brush,$pad+$unit*2,$pad+$unit*2,$unit,$unit)
  } finally {$brush.Dispose()}
})
$brand=Put $rail Label 'PocketDeck' 64 24 124 25
$brand.Font=$fonts.card
$null=CopyText $rail 'ESTUDIO LOCAL' 65 49 121 18
$null=CopyText $rail 'ESPACIO DE TRABAJO' 22 105 162 20
$sideStatus=Put $rail Panel '' 17 525 168 76
$sideStatus.BackColor=$theme.shell
Rounded $sideStatus 11
$connection=Put $sideStatus Label '•  Conectando al agente' 11 12 146 19
$connection.Font=$fonts.small
$connection.ForeColor=$theme.muted
$info=CopyText $sideStatus 'Esperando estado…' 11 40 147 22
$info.AutoEllipsis=$true

$pageIndex=Put $form Label '' 228 21 657 18
$pageIndex.ForeColor=$theme.accent
$pageIndex.Font=$fonts.small
$pageTitle=Put $form Label '' 225 41 652 49
$pageTitle.Font=$fonts.hero
$pageDesc=CopyText $form '' 229 93 675 26
$footer=CopyText $form 'El agente permanece activo al cerrar esta ventana.' 230 587 675 26
$footer.AutoEllipsis=$true

function Page {
  $page=Put $form Panel '' 221 132 691 438
  $page.BackColor=$theme.shell
  $page.Visible=$false
  $page
}
$padTab=Page
$appsTab=Page
$pairTab=Page
$prefsTab=Page
$phoneDeckTab=Page
$pages=@($padTab,$phoneDeckTab,$appsTab,$pairTab,$prefsTab)
$labels=@('Accesos táctiles','Deck del celular','Aplicaciones','Emparejamiento','Preferencias')
$subtitles=@(
  'Diseña los botones y las secuencias que vas a usar desde Android.',
  'Consulta los botones de Android y su orden, incluidos los que ya venían en la app.',
  'Elige qué aplicaciones puede abrir un teléfono vinculado.',
  'Vincula un teléfono por QR o administra los dispositivos existentes.',
  'Personaliza cómo aparece este equipo en PocketDeck.'
)
$nav=@()
for($i=0;$i -lt $labels.Length;$i++){
  $b=Put $rail Button $labels[$i] 17 (135+$i*51) 169 43
  $b.TextAlign='MiddleLeft'
  $b.Padding=[Windows.Forms.Padding]::new(13,0,3,0)
  $b.Add_Click({param($sender,$eventArgs); Select-Page ([int]$sender.AccessibleDescription)})
  $b.AccessibleDescription=[string]$i
  $nav+=$b
}
function Select-Page([int]$which) {
  $form.SuspendLayout()
  try {
    for($i=0;$i -lt $pages.Count;$i++){
      $selected=$i -eq $which
      $pages[$i].Visible=$selected
      $nav[$i].BackColor=if($selected){$theme.accentDark}else{$theme.sidebar}
      $nav[$i].ForeColor=if($selected){$theme.accent}else{$theme.muted}
      $nav[$i].Font=if($selected){$fonts.strong}else{$fonts.body}
    }
    $pageIndex.Text=('POCKETDECK STUDIO   /   {0:D2}' -f ($which+1))
    $pageTitle.Text=$labels[$which]
    $pageDesc.Text=$subtitles[$which]
  } finally {$form.ResumeLayout($true)}
  if($which -eq 1 -and $form.Visible){
    Update-PhoneDeck
    $phoneDeckTimer.Start()
  } else {
    $phoneDeckTimer.Stop()
  }
  if($which -eq 2 -and $form.Visible -and !$script:catalogLoaded){
    try { Load-AppCatalog } catch { Show-Failure $_.Exception }
  }
}

$phoneRail=Card $phoneDeckTab 0 0 203 430
$phoneContent=Card $phoneDeckTab 216 0 475 430
$null=CardTitle $phoneRail 'Teléfonos' 16 14 173
$null=CopyText $phoneRail 'Elige un equipo vinculado.' 16 46 169 30
$syncPhones=Put $phoneRail ListBox '' 16 84 171 232
$syncPhones.DisplayMember='name'
$syncPhones.AccessibleName='Teléfonos con Deck'
$phoneConnection=CopyText $phoneRail 'Consultando…' 16 328 171 36
$null=CopyText $phoneRail 'Las macros de Windows se editan en Accesos táctiles.' 16 372 170 45

$phoneDeckTitle=CardTitle $phoneContent 'Botones de Android' 17 14 438
$phoneDeckHint=CopyText $phoneContent 'Consultando el Deck sincronizado…' 18 47 438 30
$phoneButtons=Put $phoneContent ListBox '' 17 81 441 144
$phoneButtons.DisplayMember='display'
$phoneButtons.AccessibleName='Botones sincronizados del celular'
$phoneButtons.ItemHeight=29
$phoneAction=CopyText $phoneContent '' 18 233 438 21
$null=CopyText $phoneContent 'NOMBRE' 18 260 215 18
$null=CopyText $phoneContent 'ETIQUETA SECUNDARIA' 245 260 216 18
$phoneNameEdit=Field $phoneContent 17 281 215
$phoneNameEdit.AccessibleName='Nombre del botón'
$phoneNameEdit.MaxLength=80
$phoneSubtitleEdit=Field $phoneContent 244 281 214
$phoneSubtitleEdit.AccessibleName='Etiqueta secundaria del botón'
$phoneSubtitleEdit.MaxLength=100
$phoneSave=Put $phoneContent Button 'Guardar cambios' 17 332 141 37
Primary $phoneSave
$phoneUndo=Put $phoneContent Button 'Descartar' 166 332 83 37
$phoneMoveUp=Put $phoneContent Button '↑ Subir' 258 332 92 37
$phoneMoveDown=Put $phoneContent Button '↓ Bajar' 359 332 99 37
$phoneMoveUp.AccessibleName='Subir botón una posición'
$phoneMoveDown.AccessibleName='Bajar botón una posición'
$phoneEditStatus=CopyText $phoneContent '' 18 381 438 42
$script:phoneDeckJson=''
$script:phoneRefreshing=$false
$script:phoneDraft=$null
$script:phoneLocalStatus=''
$script:phoneLocalError=$false
$script:phoneReadFailed=$false
$script:phoneSubmitting=$false

function Phone-DraftChanged {
  $d=$script:phoneDraft
  $d -and ($d.title -cne $phoneNameEdit.Text -or $d.subtitle -cne $phoneSubtitleEdit.Text)
}
function Update-PhoneEditor {
  $p=$syncPhones.SelectedItem
  $button=$phoneButtons.SelectedItem
  $d=$script:phoneDraft
  $dirty=Phone-DraftChanged
  $pending=$script:phoneSubmitting -or [bool]$p.pending
  $conflict=$dirty -and (!$p -or ([string]$p.edit_token -cne $d.token))
  $editable=$p -and $p.synced -and $p.edit_token -and ($null -eq $p.editable -or [bool]$p.editable)
  $writable=$editable -and $button -and $d -and !$pending -and !$script:phoneReadFailed -and !$conflict
  $phoneNameEdit.Enabled=[bool]$writable
  $phoneSubtitleEdit.Enabled=[bool]$writable
  $phoneSave.Enabled=[bool]($writable -and $dirty -and $phoneNameEdit.Text.Trim().Length -gt 0)
  $phoneUndo.Enabled=[bool]($d -and $dirty -and !$pending)
  $phoneMoveUp.Enabled=[bool]($writable -and !$dirty -and $phoneButtons.SelectedIndex -gt 0)
  $phoneMoveDown.Enabled=[bool]($writable -and !$dirty -and $phoneButtons.SelectedIndex -lt ($phoneButtons.Items.Count-1))

  $phoneConnection.ForeColor=$theme.muted
  $phoneConnection.Text=if($script:phoneReadFailed){'No se pudo consultar el teléfono'}elseif(!$p){'Sin teléfono vinculado'}elseif(!$p.online){'Sin conexión'}elseif(!$p.synced){'Conectado · Sin copia del Deck'}else{'Conectado · Deck sincronizado'}
  if($p -and $p.online -and !$script:phoneReadFailed){$phoneConnection.ForeColor=$theme.positive}
  $phoneEditStatus.ForeColor=$theme.muted
  if($script:phoneReadFailed){
    $phoneEditStatus.Text='No se pudo consultar el Deck. Se volverá a intentar.'
    $phoneEditStatus.ForeColor=$theme.warning
  } elseif($pending){
    $phoneEditStatus.Text=if($p.online){'Cambio enviado. Esperando confirmación del celular…'}else{'Cambio en cola. Se aplicará cuando PocketDeck vuelva a conectarse.'}
    $phoneEditStatus.ForeColor=$theme.accent
  } elseif($conflict){
    $phoneEditStatus.Text='El Deck cambió en el celular. Descarta este borrador y vuelve a editar.'
    $phoneEditStatus.ForeColor=$theme.warning
  } elseif($script:phoneLocalStatus){
    $phoneEditStatus.Text=$script:phoneLocalStatus
    $phoneEditStatus.ForeColor=if($script:phoneLocalError){$theme.warning}else{$theme.positive}
  } elseif($p.edit_result){
    $phoneEditStatus.Text=[string]$p.edit_result
  } elseif($p -and !$p.online -and !$editable){
    $phoneEditStatus.Text='Sin conexión. Abre PocketDeck en el celular para sincronizar una copia editable.'
  } elseif($dirty){
    $phoneEditStatus.Text='Tienes cambios sin guardar. Guarda o descarta antes de mover el botón.'
  } elseif($editable -and !$p.online){
    $phoneEditStatus.Text='Puedes editar esta copia. Los cambios quedan en cola hasta que se conecte el celular.'
  } elseif($button){
    $phoneEditStatus.Text='La acción y el icono del botón no se cambian aquí.'
  } else {
    $phoneEditStatus.Text='Selecciona un botón para editar su nombre o moverlo.'
  }
}

function Load-PhoneSelection {
  $p=$syncPhones.SelectedItem
  $b=$phoneButtons.SelectedItem
  $wasRefreshing=$script:phoneRefreshing
  $script:phoneRefreshing=$true
  try {
    $script:phoneDraft=if($p -and $b) {
      @{device=[string]$p.id;id=[long]$b.id;token=[string]$p.edit_token;title=[string]$b.title;subtitle=[string]$b.subtitle}
    } else {$null}
    $phoneAction.Text=if($b){'ACCIÓN  ·  '+[string]$b.kind}else{'EDITOR DE BOTÓN'}
    $phoneNameEdit.Text=if($b){[string]$b.title}else{''}
    $phoneSubtitleEdit.Text=if($b){[string]$b.subtitle}else{''}
  } finally {$script:phoneRefreshing=$wasRefreshing}
  Update-PhoneEditor
}

function Render-PhoneDeck([long]$keep=0, [bool]$preserve=$false) {
  $p=$syncPhones.SelectedItem
  $d=$script:phoneDraft
  $script:phoneRefreshing=$true
  try {
    $phoneButtons.BeginUpdate()
    $phoneButtons.Items.Clear()
    $phoneDeckTitle.Text=if($p){[string]$p.name}else{'Botones de Android'}
    $buttons=@($p.buttons | Where-Object { $_ })
    $phoneDeckHint.Text=if(!$p -or !$p.synced){'Abre PocketDeck en un celular emparejado para sincronizar.'}
      elseif(!$buttons.Count){'Este celular no tiene botones del Deck.'}
      else{"$($buttons.Count) botones  /  En el mismo orden que en Android"}
    foreach($b in $buttons){
      $name='{0:D2}   {1}' -f ($phoneButtons.Items.Count+1),$b.title
      if($b.subtitle){$name+='   ·   '+$b.subtitle}
      $row=[pscustomobject]@{id=[long]$b.id;title=$b.title;subtitle=$b.subtitle;kind=$b.kind;display=$name}
      $index=$phoneButtons.Items.Add($row)
      if($keep -gt 0 -and $row.id -eq $keep){$phoneButtons.SelectedIndex=$index}
    }
    if($phoneButtons.SelectedIndex -lt 0 -and $phoneButtons.Items.Count -gt 0){$phoneButtons.SelectedIndex=0}
  } finally {
    $phoneButtons.EndUpdate()
    $script:phoneRefreshing=$false
  }
  if($preserve -and $d -and [string]$p.id -eq $d.device -and $phoneButtons.SelectedItem.id -eq $d.id){
    Update-PhoneEditor
  } else { Load-PhoneSelection }
}

function Update-PhoneDeck {
  try {
    $data=Call-Agent @{op='phone_decks'}
    $script:phoneReadFailed=$false
    $serialized=ConvertTo-Json -InputObject $data -Depth 7 -Compress
    if($serialized -ceq $script:phoneDeckJson){Update-PhoneEditor; return}
    $script:phoneDeckJson=$serialized
    $oldPhone=$syncPhones.SelectedItem
    $oldButton=$phoneButtons.SelectedItem
    $preserve=[bool](Phone-DraftChanged)
    $script:phoneRefreshing=$true
    try {
      $syncPhones.BeginUpdate()
      $syncPhones.Items.Clear()
      foreach($phone in @($data.phones)){
        if(!$phone){continue}
        $index=$syncPhones.Items.Add($phone)
        if($oldPhone -and $oldPhone.id -eq $phone.id){$syncPhones.SelectedIndex=$index}
      }
      if($syncPhones.SelectedIndex -lt 0 -and $syncPhones.Items.Count -gt 0){$syncPhones.SelectedIndex=0}
    } finally {
      $syncPhones.EndUpdate()
      $script:phoneRefreshing=$false
    }
    $keep=if($oldPhone -and $oldPhone.id -eq $syncPhones.SelectedItem.id -and $oldButton){[long]$oldButton.id}else{0}
    Render-PhoneDeck $keep $preserve
  } catch {
    $script:phoneReadFailed=$true
    Update-PhoneEditor
  }
}

function Submit-PhoneEdit([int]$move) {
  $d=$script:phoneDraft
  $p=$syncPhones.SelectedItem
  if(!$d -or !$p -or !$p.edit_token -or ($null -ne $p.editable -and !$p.editable) -or $d.token -cne [string]$p.edit_token -or $script:phoneReadFailed -or $script:phoneSubmitting -or $p.pending){return}
  $script:phoneSubmitting=$true
  $script:phoneLocalStatus=''
  Update-PhoneEditor
  try {
    $result=Call-Agent @{
      op='phone_deck_edit';device_id=$d.device;phone_button_id=$d.id;phone_expected_token=$d.token
      phone_title=$phoneNameEdit.Text.Trim();phone_subtitle=$phoneSubtitleEdit.Text.Trim();phone_move=$move
    }
    # Don't claim success until the phone's next snapshot acknowledges it.
    $script:phoneLocalStatus=''
    $script:phoneLocalError=$false
    Load-PhoneSelection
  } catch {
    $script:phoneLocalStatus=$_.Exception.Message
    $script:phoneLocalError=$true
  } finally {
    $script:phoneSubmitting=$false
    Update-PhoneDeck
  }
}

function Discard-PhonePrompt {
  if(!(Phone-DraftChanged)){return $true}
  [Windows.Forms.MessageBox]::Show($form,'El cambio todavía no se ha guardado. ¿Descartarlo?','Descartar borrador','YesNo','Question','Button2') -eq 'Yes'
}

$syncPhones.Add_SelectedIndexChanged({
  if($script:phoneRefreshing){return}
  if(!(Discard-PhonePrompt)){
    $script:phoneRefreshing=$true
    try {for($i=0;$i -lt $syncPhones.Items.Count;$i++){if($syncPhones.Items[$i].id -eq $script:phoneDraft.device){$syncPhones.SelectedIndex=$i;break}}}
    finally {$script:phoneRefreshing=$false}
    return
  }
  $script:phoneLocalStatus=''
  Render-PhoneDeck
})
$phoneButtons.Add_SelectedIndexChanged({
  if($script:phoneRefreshing){return}
  if(!(Discard-PhonePrompt)){
    $script:phoneRefreshing=$true
    try {for($i=0;$i -lt $phoneButtons.Items.Count;$i++){if($phoneButtons.Items[$i].id -eq $script:phoneDraft.id){$phoneButtons.SelectedIndex=$i;break}}}
    finally {$script:phoneRefreshing=$false}
    return
  }
  $script:phoneLocalStatus=''
  Load-PhoneSelection
})
$phoneNameEdit.Add_TextChanged({if(!$script:phoneRefreshing){Update-PhoneEditor}})
$phoneSubtitleEdit.Add_TextChanged({if(!$script:phoneRefreshing){Update-PhoneEditor}})
$phoneSave.Add_Click({Submit-PhoneEdit 0})
$phoneUndo.Add_Click({$script:phoneLocalStatus=''; Load-PhoneSelection})
$phoneMoveUp.Add_Click({Submit-PhoneEdit -1})
$phoneMoveDown.Add_Click({Submit-PhoneEdit 1})
$phoneDeckTimer=[Windows.Forms.Timer]::new()
$phoneDeckTimer.Interval=2000
$phoneDeckTimer.Add_Tick({Update-PhoneDeck})
Update-PhoneEditor

$c1=Card $appsTab 0 0 331 430
$c2=Card $appsTab 344 0 347 430
$null=CardTitle $c1 'Menú Inicio' 17 14 292
$null=CopyText $c1 'Busca una app instalada o elige su ejecutable.' 17 46 295 27
$search=Field $c1 17 72 297
$search.AccessibleName='Buscar aplicaciones'
$catalog=Put $c1 ListBox '' 17 120 297 250
$catalog.DisplayMember='Name'
$catalog.AccessibleName='Aplicaciones instaladas'
$approve=Put $c1 Button 'Autorizar seleccionada' 17 383 169 33
$browse=Put $c1 Button 'Elegir .exe…' 194 383 120 33
$null=CardTitle $c2 'Apps autorizadas' 17 14 300
$null=CopyText $c2 'Solo estas aparecen al crear un botón de apertura.' 17 46 314 31
$apps=Put $c2 ListBox '' 17 87 313 283
$apps.DisplayMember='name'
$apps.AccessibleName='Aplicaciones autorizadas'
$rename=Put $c2 Button 'Renombrar' 17 383 133 33
$remove=Put $c2 Button 'Quitar permiso' 158 383 172 33

$qcard=Card $pairTab 0 0 309 430
$phoneCard=Card $pairTab 322 0 369 430
$null=CardTitle $qcard 'Vincula tu celular' 17 14 270
$null=CopyText $qcard 'Abre PocketDeck → PC en Android y escanea.' 17 47 273 33
$qrBox=Put $qcard PictureBox '' 24 83 260 260
$qrBox.SizeMode='CenterImage'
$qrBox.BackColor=$theme.input
Rounded $qrBox 10
$qrBtn=Put $qcard Button 'Generar QR' 18 370 128 35
$qrInfo=CopyText $qcard 'Sin QR activo' 159 380 129 23
$null=CardTitle $phoneCard 'Teléfonos vinculados' 17 14 325
$null=CopyText $phoneCard 'Puedes revocar el acceso sin desinstalar la app.' 17 48 328 28
$phones=Put $phoneCard ListBox '' 17 87 334 265
$phones.DisplayMember='name'
$phones.AccessibleName='Teléfonos vinculados'
$revoke=Put $phoneCard Button 'Revocar teléfono' 17 370 163 35
$refresh=Put $phoneCard Button 'Actualizar lista' 189 370 162 35

$pCard=Card $prefsTab 0 0 691 164
$appearanceCard=Card $prefsTab 0 178 691 141
$nCard=Card $prefsTab 0 333 691 97
$null=CardTitle $pCard 'Identidad del equipo' 21 17 638
$null=CopyText $pCard 'Este nombre aparece en la app de Android.' 22 51 632 23
$pcName=Field $pCard 21 90 466
$pcName.AccessibleName='Nombre del equipo'
$pcName.MaxLength=64
$save=Put $pCard Button 'Guardar nombre' 499 90 169 37
$null=CardTitle $nCard 'Conexión local' 21 11 638
$detail=CopyText $nCard '' 22 46 638 34
$null=CardTitle $appearanceCard 'Apariencia de Studio' 21 10 638
$null=CopyText $appearanceCard 'Cambia el tema del panel en este PC.' 22 41 638 19
$appearanceTheme=Put $appearanceCard ComboBox '' 21 75 231 35
$appearanceTheme.DropDownStyle='DropDownList'
$appearanceTheme.AccessibleName='Tema de Studio'
foreach($key in $appearancePresets.Keys){$null=$appearanceTheme.Items.Add($appearancePresets[$key].label)}
$appearanceTheme.SelectedIndex=[Array]::IndexOf([string[]]@($appearancePresets.Keys),[string]$appearance.id)
$chooseAccent=Put $appearanceCard Button 'Elegir color…' 264 72 139 37
$resetAccent=Put $appearanceCard Button 'Color del tema' 413 72 137 37
$accentSample=Put $appearanceCard Panel '' 566 74 100 34
$accentSample.BackColor=$theme.accent
Rounded $accentSample 7
$accentSampleText=Put $accentSample Label ([Drawing.ColorTranslator]::ToHtml($theme.accent)) 1 2 98 30
$accentSampleText.ForeColor=$theme.ink
$accentSampleText.TextAlign='MiddleCenter'
$accentSampleText.Font=$fonts.small
$resetAccent.Enabled=[bool]$appearance.accent
function Repaint-Studio($control,$replacement) {
  foreach($property in @('BackColor','ForeColor')){
    $current=$control.$property.ToArgb()
    if($replacement.ContainsKey($current)){$control.$property=$replacement[$current]}
  }
  if($control -is [Windows.Forms.Button]){
    foreach($property in @('BorderColor','MouseOverBackColor','MouseDownBackColor')){
      $current=$control.FlatAppearance.$property.ToArgb()
      if($replacement.ContainsKey($current)){$control.FlatAppearance.$property=$replacement[$current]}
    }
  }
  foreach($child in $control.Controls){Repaint-Studio $child $replacement}
  $control.Invalidate()
}
function Change-Appearance([string]$id,[string]$accent) {
  $new=@{id=$id;accent=$accent}
  Save-Appearance $new
  $replacement=@{}
  $next=Get-ThemePalette $id $accent
  foreach($key in @('shell','sidebar','surface','input','border','hover','muted','text','accent','accentDark','ink','primaryHover','positive','warning')){
    $replacement[$theme[$key].ToArgb()]=$next[$key]
  }
  foreach($key in @($next.Keys)){$theme[$key]=$next[$key]}
  $appearance.id=$id
  $appearance.accent=$accent
  $form.SuspendLayout()
  try {Repaint-Studio $form $replacement}finally{$form.ResumeLayout($true)}
  $accentSample.BackColor=$theme.accent
  $accentSampleText.ForeColor=$theme.ink
  $accentSampleText.Text=[Drawing.ColorTranslator]::ToHtml($theme.accent)
  $resetAccent.Enabled=[bool]$accent
  Notice 'Apariencia guardada en este PC.'
}
$appearanceTheme.Add_SelectedIndexChanged({
  try {
    if($appearanceTheme.SelectedIndex -ge 0){
      $keys=[string[]]@($appearancePresets.Keys)
      Change-Appearance $keys[$appearanceTheme.SelectedIndex] ''
    }
  } catch { Show-Failure $_.Exception }
})
$chooseAccent.Add_Click({
  $dialog=[Windows.Forms.ColorDialog]::new()
  try {
    $dialog.FullOpen=$true
    $dialog.Color=$theme.accent
    if($dialog.ShowDialog($form) -eq 'OK'){
      $selected=('#{0:X2}{1:X2}{2:X2}' -f $dialog.Color.R,$dialog.Color.G,$dialog.Color.B)
      Change-Appearance $appearance.id $selected
    }
  } catch { Show-Failure $_.Exception } finally { $dialog.Dispose() }
})
$resetAccent.Add_Click({try {Change-Appearance $appearance.id ''} catch { Show-Failure $_.Exception }})

$library=Card $padTab 0 0 225 430
$editor=Card $padTab 238 0 453 430
$empty=Card $padTab 238 0 453 430
$null=CardTitle $library 'Mis botones' 14 15 196
$padHint=CopyText $library 'Todavía no hay botones' 15 46 193 25
$padList=Put $library ListBox '' 14 82 196 276
$padList.DisplayMember='name'
$padList.AccessibleName='Botones para Android'
$padNew=Put $library Button '+  Nuevo' 14 377 92 35
Primary $padNew
$padDelete=Put $library Button 'Eliminar…' 114 377 96 35

$emptyMark=Put $empty Panel '' 27 111 46 46
$emptyMark.BackColor=$theme.accentDark
Rounded $emptyMark 13
$emptyGlyph=Put $emptyMark Label '+' 0 0 46 42
$emptyGlyph.TextAlign='MiddleCenter'
$emptyGlyph.Font=$fonts.hero
$emptyGlyph.ForeColor=$theme.accent
$emptyTitle=CardTitle $empty 'Tu Deck empieza aquí' 27 174 400
$emptyBody=CopyText $empty 'Crea un botón que abra varias apps desde el celular. Ponle nombre, agrega pasos y, si quieres, asígnale un GIF.' 28 211 379 55
$emptyNew=Put $empty Button 'Crear un acceso' 27 279 164 37
Primary $emptyNew
$emptyNew.Add_Click({$padNew.PerformClick()})

$editorTitle=CardTitle $editor 'Nuevo acceso' 17 14 407
$null=CopyText $editor 'NOMBRE DEL BOTÓN' 18 52 410 18
$padName=Field $editor 17 72 419
$padName.AccessibleName='Nombre del botón'
$padName.MaxLength=64
$padGif=Put $editor Button 'Elegir GIF…' 17 121 100 29
$padClearGif=Put $editor Button 'Quitar GIF' 125 121 89 29
$padGifLabel=CopyText $editor 'Sin GIF' 225 130 209 22
$padGifLabel.AutoEllipsis=$true
$null=CopyText $editor 'PASOS  /  EN ORDEN' 18 168 417 23
$padStepsList=Put $editor ListBox '' 17 194 337 116
$padStepsList.AccessibleName='Pasos en orden'
$padUp=Put $editor Button 'Subir' 364 194 72 32
$padDown=Put $editor Button 'Bajar' 364 236 72 32
$padRemoveStep=Put $editor Button 'Quitar' 364 278 72 32
$padApp=Put $editor Button 'Elegir aplicación ▾' 17 324 128 35
$padApp.TextAlign='MiddleLeft'
$padApp.Padding=[Windows.Forms.Padding]::new(6,0,3,0)
$padApp.AccessibleName='Elegir aplicación autorizada'
$script:selectedPadApp=$null
function Set-PadApp($app) {
  $script:selectedPadApp=$app
  $label=if($app){[string]$app.name}else{'Elegir aplicación'}
  if($label.Length -gt 20){$label=$label.Substring(0,19)+'…'}
  $padApp.Text=$label+' ›'
  $padApp.AccessibleName=if($app){"Cambiar aplicación: $($app.name)"}else{'Elegir aplicación'}
}
function Find-PadAppRows([string]$query) {
  foreach($app in $script:cachedApps) {
    if(([string]$app.name).IndexOf($query,[StringComparison]::CurrentCultureIgnoreCase) -ge 0){
      [pscustomobject]@{label=([string]$app.name+'   ·   Autorizada'); app=$app; entry=$null}
    }
  }
  foreach($entry in $script:installedApps) {
    if(([string]$entry.Name).IndexOf($query,[StringComparison]::CurrentCultureIgnoreCase) -lt 0){continue}
    if($entry.AppID -and ($script:cachedApps | Where-Object {$_.start_id -eq $entry.AppID})){continue}
    [pscustomobject]@{label=([string]$entry.Name+'   ·   Menú Inicio'); app=$null; entry=$entry}
  }
}
function Confirm-PadApproval([string]$name) {
  $message="¿Autorizar $name para que los teléfonos emparejados con PocketDeck puedan abrirla?"
  [Windows.Forms.MessageBox]::Show($form,$message,'Autorizar apertura','YesNo','Question','Button2') -eq [Windows.Forms.DialogResult]::Yes
}
function Pick-PadApp {
  try { if(!$script:catalogLoaded){Load-AppCatalog} } catch { Notice 'No pude leer el menú Inicio. Puedes elegir el .exe.' }
  $dlg=[Windows.Forms.Form]::new()
  try {
    $dlg.Text='Elegir aplicación para abrir'
    $dlg.ClientSize=[Drawing.Size]::new(510,392)
    $dlg.StartPosition='CenterParent'
    $dlg.BackColor=$theme.shell
    $dlg.Font=$form.Font
    $dlg.AutoScaleMode=[Windows.Forms.AutoScaleMode]::Dpi
    $dlg.FormBorderStyle='FixedDialog'
    $dlg.MaximizeBox=$false
    $null=CopyText $dlg 'Busca una app. Si no está autorizada, te pediré permiso al elegirla.' 15 15 480 25
    $q=Field $dlg 15 45 480
    $q.AccessibleName='Buscar aplicaciones instaladas y autorizadas'
    $list=Put $dlg ListBox '' 15 82 480 247
    $list.AccessibleName='Aplicaciones para abrir'
    $pickerExe=Put $dlg Button 'Elegir .exe…' 15 346 123 32
    $cancel=Put $dlg Button 'Cancelar' 288 346 95 32
    $select=Put $dlg Button 'Elegir' 393 346 102 32
    Primary $select
    $dlg.AcceptButton=$select
    $dlg.CancelButton=$cancel
    $cancel.DialogResult='Cancel'
    $dlg.Tag=$null
    $list.Tag=@()
    $filter={
      $rows=@(Find-PadAppRows $q.Text.Trim())
      $list.BeginUpdate()
      try {
        $list.Items.Clear()
        $list.Tag=$rows
        foreach($row in $rows){$null=$list.Items.Add($row.label)}
        if($rows.Count -gt 0){$list.SelectedIndex=0}
        $select.Enabled=($rows.Count -gt 0)
      } finally { $list.EndUpdate() }
    }
    $finish={
      if($list.SelectedIndex -lt 0){return}
      $row=$list.Tag[$list.SelectedIndex]
      if($row.app){
        $dlg.Tag=$row.app
      } else {
        $entry=$row.entry
        if(!(Confirm-PadApproval $entry.Name)){return}
        try {
          $data=Call-Agent (App-ApprovalRequest $entry $entry.Name)
          Refresh-View $data
          $dlg.Tag=@($data.apps)[-1]
        } catch { Show-Failure $_.Exception; return }
      }
      $dlg.DialogResult='OK'
    }
    $q.Add_TextChanged($filter)
    $select.Add_Click($finish)
    $list.Add_DoubleClick($finish)
    $pickerExe.Add_Click({
      $file=[Windows.Forms.OpenFileDialog]::new()
      try {
        $file.Title='Elegir programa para PocketDeck'
        $file.Filter='Aplicaciones (*.exe)|*.exe'
        $file.CheckFileExists=$true
        if($file.ShowDialog($dlg) -ne 'OK'){return}
        $name=[IO.Path]::GetFileNameWithoutExtension($file.FileName)
        if(!(Confirm-PadApproval $name)){return}
        $data=Call-Agent @{op='pad_approve'; name=$name; target=$file.FileName}
        Refresh-View $data
        $dlg.Tag=@($data.apps)[-1]
        $dlg.DialogResult='OK'
      } catch { Show-Failure $_.Exception } finally { $file.Dispose() }
    })
    & $filter
    $dlg.Add_Shown({$null=$q.Focus()})
    if($dlg.ShowDialog($form) -eq 'OK'){$dlg.Tag}
  } finally { $dlg.Dispose() }
}
$padApp.Add_Click({
  try { $app=Pick-PadApp; if($app){Set-PadApp $app; $padLaunch.Enabled=$true} }
  catch { Show-Failure $_.Exception }
})
$padLaunch=Put $editor Button 'Añadir apertura' 151 324 103 35
$padKill=Put $editor Button 'Forzar cierre…' 260 324 88 35
$padWait=Put $editor Button 'Espera…' 354 324 82 35
$padOptions=Put $editor Button 'Repetir / Cron…' 17 377 122 35
$padHelp=CopyText $editor '1 vuelta' 148 380 113 28
$padHelp.AutoEllipsis=$true
$padSave=Put $editor Button 'Guardar botón' 271 377 165 35
Primary $padSave

$script:padRepeat=1
$script:padSchedule=$null
function Show-PadAutomationSummary {
  $label=if($script:padRepeat -eq 1){'1 vuelta'}else{"$($script:padRepeat) vueltas"}
  if($script:padSchedule){$label+=' · Cron activo'}
  $padHelp.Text=$label
}
function Edit-PadAutomation([bool]$waitOnly) {
  $dlg=[Windows.Forms.Form]::new()
  try {
    $dlg.Text=if($waitOnly){'Añadir espera'}else{'Repetición y horario'}
    $dlg.ClientSize=if($waitOnly){[Drawing.Size]::new(376,148)}else{[Drawing.Size]::new(438,258)}
    $dlg.StartPosition='CenterParent'
    $dlg.BackColor=$theme.shell
    $dlg.Font=$form.Font
    $dlg.AutoScaleMode=[Windows.Forms.AutoScaleMode]::Dpi
    $dlg.FormBorderStyle='FixedDialog'
    $dlg.MaximizeBox=$false
    $value=[Windows.Forms.NumericUpDown]::new()
    $value.Location=[Drawing.Point]::new(18,48)
    $value.Size=[Drawing.Size]::new(101,30)
    $value.BackColor=$theme.input
    $value.ForeColor=$theme.text
    $dlg.Controls.Add($value)
    if($waitOnly) {
      $null=CopyText $dlg 'Espera en segundos · 0.1 a 15' 18 16 335 26
      $value.AccessibleName='Espera en segundos'
      $value.DecimalPlaces=1
      $value.Increment=[decimal]0.1
      $value.Minimum=[decimal]0.1
      $value.Maximum=15
      $value.Value=1
    } else {
      $null=CopyText $dlg 'Repite la secuencia completa de 1 a 5 veces.' 18 16 396 25
      $value.AccessibleName='Número de vueltas'
      $value.Minimum=1
      $value.Maximum=5
      $value.Value=$script:padRepeat
      $cronOn=Put $dlg CheckBox 'Ejecutar según cron' 18 92 388 22
      $cron=Field $dlg 18 121 401
      $cron.AccessibleName='Cron de cinco campos'
      $cron.MaxLength=128
      $cron.Text=if($script:padSchedule){$script:padSchedule}else{'0 18 * * 1-5'}
      $cronOn.Checked=[bool]$script:padSchedule
      $cron.Enabled=$cronOn.Checked
      $cronOn.Add_CheckedChanged({$cron.Enabled=$cronOn.Checked})
      $null=CopyText $dlg 'minuto hora día mes día-semana · hora local de Windows' 18 158 406 20
      $null=CopyText $dlg 'Solo con Studio abierto. Sin recuperar horarios perdidos.' 18 179 407 27
    }
    $y=$dlg.ClientSize.Height-47
    $ok=Put $dlg Button 'Aplicar' ($dlg.ClientSize.Width-190) $y 80 32
    $cancel=Put $dlg Button 'Cancelar' ($dlg.ClientSize.Width-101) $y 85 32
    Primary $ok
    $cancel.DialogResult='Cancel'
    $dlg.AcceptButton=$ok
    $dlg.CancelButton=$cancel
    $ok.Add_Click({
      if(!$waitOnly -and $cronOn.Checked -and !$cron.Text.Trim()){
        $null=[Windows.Forms.MessageBox]::Show($dlg,'Escribe una expresión cron de cinco campos.','Falta el horario')
        return
      }
      $dlg.DialogResult='OK'
    })
    if($dlg.ShowDialog($form) -eq 'OK'){
      if($waitOnly) {
        $millis=[int]($value.Value*1000)
        $script:padSteps+=@{kind='wait';target=$millis.ToString([Globalization.CultureInfo]::InvariantCulture)}
        Update-PadSteps ($script:padSteps.Count-1)
      } else {
        $script:padRepeat=[int]$value.Value
        $script:padSchedule=if($cronOn.Checked){$cron.Text.Trim()}else{$null}
        Show-PadAutomationSummary
      }
    }
  } finally { $dlg.Dispose() }
}
$padWait.Add_Click({
  if($script:padSteps.Count -ge 8){Notice 'El límite es de 8 pasos.';return}
  Edit-PadAutomation $true
})
$padOptions.Add_Click({Edit-PadAutomation $false})


$script:padEditing=''
$script:padGifPath=$null
$script:padSteps=@()
$script:cachedPads=@()
$script:cachedApps=@()
$script:skipPadSelection=$false
function Update-PadSteps([int]$index=-1) {
  $padStepsList.Items.Clear()
  $i=0
  foreach($step in @($script:padSteps)) {
    $i++
    if($step.kind -eq 'launch'){
      $app=@($script:cachedApps | Where-Object { $_.id -eq $step.target } | Select-Object -First 1)
      $name=if($app.Count -gt 0){$app[0].name}else{'App ya no autorizada'}
      $item="$i. Abrir $name"
    } elseif($step.kind -eq 'wait') {
      $item="$i. Esperar $([decimal]$step.target/1000) s"
    } else {
      $item="$i. Forzar cierre: $([IO.Path]::GetFileName($step.target))"
    }
    $null=$padStepsList.Items.Add($item)
  }
  if($index -ge 0 -and $index -lt $padStepsList.Items.Count){$padStepsList.SelectedIndex=$index}
}
function Edit-Pad($entry,[bool]$create=$false) {
  $active=($null -ne $entry) -or $create
  $editor.Visible=$active
  $empty.Visible=-not $active
  $editorTitle.Text=if($entry){'Editar acceso'}else{'Nuevo acceso'}
  $script:padEditing=if($entry){[string]$entry.id}else{''}
  $padName.Text=if($entry){[string]$entry.name}else{''}
  $script:padSteps=@()
  if($entry){foreach($step in @($entry.steps)){if($step){$script:padSteps+=@{kind=[string]$step.kind;target=[string]$step.target}}}}
  $script:padRepeat=if($entry.repeat_count){[int]$entry.repeat_count}else{1}
  $script:padSchedule=if($entry.schedule){[string]$entry.schedule}else{$null}
  Show-PadAutomationSummary
  $script:padGifPath=$null
  $padGifLabel.Text=if($entry -and $entry.icon_revision){'GIF guardado'}else{'Sin GIF'}
  $padDelete.Enabled=[bool]$entry
  Update-PadSteps
}
function Update-PadList($data,[string]$preferred='',[string]$name='') {
  $script:cachedPads=@($data.pads | Where-Object { $_ })
  $script:cachedApps=@($data.apps | Where-Object { $_ -and $_.macro_allowed -ne $false } | Sort-Object name)
  $padHint.Text=switch($script:cachedPads.Count){0{'Todavía no hay botones'} 1{'1 botón disponible'} default{"$($script:cachedPads.Count) botones disponibles"}}
  $emptyTitle.Text=if($script:cachedPads.Count -eq 0){'Tu Deck empieza aquí'}else{'Elige un botón'}
  $emptyBody.Text=if($script:cachedPads.Count -eq 0){'Crea un botón que abra varias apps desde el celular. Ponle nombre, agrega pasos y, si quieres, asígnale un GIF.'}else{'Selecciona un acceso de la izquierda para editarlo o crea uno nuevo.'}
  $priorApp=$script:selectedPadApp
  $nextApp=$null
  if($priorApp){$nextApp=$script:cachedApps | Where-Object {$_.id -eq $priorApp.id} | Select-Object -First 1}
  if(!$nextApp -and $script:cachedApps.Count){$nextApp=$script:cachedApps[0]}
  Set-PadApp $nextApp
  $padApp.Enabled=$true
  $padLaunch.Enabled=[bool]$nextApp
  Show-PadAutomationSummary
  $script:skipPadSelection=$true
  try {
    $padList.Items.Clear()
    foreach($pad in $script:cachedPads){
      $index=$padList.Items.Add($pad)
      if(($preferred -and $pad.id -eq $preferred) -or (!$preferred -and $name -and $pad.name -ceq $name)){
        $padList.SelectedIndex=$index
      }
    }
  } finally { $script:skipPadSelection=$false }
  $padDelete.Enabled=($padList.SelectedIndex -ge 0)
}
$padList.Add_SelectedIndexChanged({
  if(!$script:skipPadSelection){Edit-Pad $padList.SelectedItem}
})
$padNew.Add_Click({
  $padList.ClearSelected()
  Edit-Pad $null $true
  $null=$padName.Focus()
})
$padLaunch.Add_Click({
  if(!$script:selectedPadApp){Notice 'Elige una aplicación autorizada.';return}
  if($script:padSteps.Count -ge 8){Notice 'El límite es de 8 pasos.';return}
  $script:padSteps+=@{kind='launch';target=[string]$script:selectedPadApp.id}
  Update-PadSteps ($script:padSteps.Count-1)
})
function Pick-KillTarget {
  $dialog=[Windows.Forms.Form]::new()
  try {
    $dialog.Text='Elegir aplicación para cierre forzado'
    $dialog.ClientSize=[Drawing.Size]::new(550,374)
    $dialog.StartPosition='CenterParent'
    $dialog.FormBorderStyle='FixedDialog'
    $dialog.MaximizeBox=$false
    $dialog.MinimizeBox=$false
    $dialog.BackColor=$theme.shell
    $dialog.Font=$form.Font
    $dialog.AutoScaleMode=[Windows.Forms.AutoScaleMode]::Dpi
    $dialog.Tag=''
    $null=Put $dialog Label 'Apps abiertas en esta sesión' 15 13 510 24
    $openApps=Put $dialog ListBox '' 15 43 520 211
    $openApps.DisplayMember='label'
    $hint=Put $dialog Label 'Selecciona una app abierta o busca el archivo .exe.' 15 264 520 40
    $hint.ForeColor=$theme.muted
    $hint.AutoEllipsis=$true
    $browseTarget=Put $dialog Button 'Buscar .exe…' 15 325 126 33
    $cancelTarget=Put $dialog Button 'Cancelar' 313 325 102 33
    $useTarget=Put $dialog Button 'Seleccionar' 423 325 112 33
    Primary $useTarget
    $useTarget.Enabled=$false
    $cancelTarget.DialogResult='Cancel'
    $dialog.CancelButton=$cancelTarget
    $dialog.AcceptButton=$useTarget
    $sessionId=(Get-Process -Id $PID).SessionId
    $seen=@{}
    foreach($proc in (Get-Process | Sort-Object ProcessName)){
      try {
        if($proc.SessionId -ne $sessionId){continue}
        $path=$proc.Path
        if(!$path -or !$path.EndsWith('.exe',[StringComparison]::OrdinalIgnoreCase)){continue}
        if($proc.MainWindowHandle -eq [IntPtr]::Zero -and $path -notmatch '\\WindowsApps\\'){continue}
        if($seen.ContainsKey($path)){continue}
        $seen[$path]=$true
        $label=if($proc.MainWindowTitle){"$($proc.ProcessName)  ·  $($proc.MainWindowTitle)"}else{$proc.ProcessName}
        $null=$openApps.Items.Add([pscustomobject]@{label=$label;path=$path})
      } catch { continue }
    }
    $openApps.Add_SelectedIndexChanged({
      $useTarget.Enabled=($null -ne $openApps.SelectedItem)
      if($openApps.SelectedItem){$hint.Text=$openApps.SelectedItem.path}
    }.GetNewClosure())
    $useTarget.Add_Click({
      if($openApps.SelectedItem){
        $dialog.Tag=$openApps.SelectedItem.path
        $dialog.DialogResult='OK'
      }
    }.GetNewClosure())
    $openApps.Add_DoubleClick({$useTarget.PerformClick()}.GetNewClosure())
    $browseTarget.Add_Click({
      $pick=[Windows.Forms.OpenFileDialog]::new()
      try {
        $pick.Title='Selecciona el .exe exacto que se podrá cerrar'
        $pick.Filter='Aplicaciones (*.exe)|*.exe'
        $pick.CheckFileExists=$true
        if($pick.ShowDialog($dialog) -eq 'OK'){
          $dialog.Tag=$pick.FileName
          $dialog.DialogResult='OK'
        }
      } finally { $pick.Dispose() }
    }.GetNewClosure())
    if($dialog.ShowDialog($form) -eq 'OK'){[string]$dialog.Tag}
  } finally {$dialog.Dispose()}
}
$padKill.Add_Click({
  if($script:padSteps.Count -ge 8){Notice 'El límite es de 8 pasos.';return}
  try {
    $target=Pick-KillTarget
    if(!$target){return}
    $message="Este paso forzará el cierre de este ejecutable y podría perder cambios sin guardar. ¿Añadirlo al botón?"+[Environment]::NewLine+[Environment]::NewLine+$target
    if([Windows.Forms.MessageBox]::Show($form,$message,'Permitir cierre forzado','YesNo','Warning','Button2') -ne 'Yes'){return}
    $script:padSteps+=@{kind='kill';target=$target}
    Update-PadSteps ($script:padSteps.Count-1)
  } catch { Show-Failure $_.Exception }
})
function Move-PadStep([int]$offset) {
  $i=$padStepsList.SelectedIndex
  $j=$i+$offset
  if($i -lt 0 -or $j -lt 0 -or $j -ge $script:padSteps.Count){return}
  $swap=$script:padSteps[$i]
  $script:padSteps[$i]=$script:padSteps[$j]
  $script:padSteps[$j]=$swap
  Update-PadSteps $j
}
$padUp.Add_Click({Move-PadStep -1})
$padDown.Add_Click({Move-PadStep 1})
$padRemoveStep.Add_Click({
  $i=$padStepsList.SelectedIndex
  if($i -lt 0){return}
  $newSteps=@()
  for($j=0;$j -lt $script:padSteps.Count;$j++){if($j -ne $i){$newSteps+=$script:padSteps[$j]}}
  $script:padSteps=$newSteps
  Update-PadSteps ([Math]::Min($i,$script:padSteps.Count-1))
})
$padGif.Add_Click({
  $pick=[Windows.Forms.OpenFileDialog]::new()
  try {
    $pick.Title='Elige un GIF local (se reduce al guardar si hace falta)'
    $pick.Filter='Imágenes animadas (*.gif)|*.gif'
    $pick.CheckFileExists=$true
    if($pick.ShowDialog($form) -ne 'OK'){return}
    $script:padGifPath=$pick.FileName
    $padGifLabel.Text=[IO.Path]::GetFileName($pick.FileName)
  } catch { Show-Failure $_.Exception } finally { $pick.Dispose() }
})
$padClearGif.Add_Click({
  $script:padGifPath=''
  $padGifLabel.Text='Sin GIF'
})
$padSave.Add_Click({
  try {
    $name=$padName.Text.Trim()
    if(!$name){Notice 'Escribe el nombre del botón.';return}
    if($script:padSteps.Count -eq 0){Notice 'Añade al menos un paso.';return}
    $request=@{op='pad_save';id=$script:padEditing;name=$name;steps=@($script:padSteps);repeat_count=$script:padRepeat;schedule=$script:padSchedule}
    if($null -ne $script:padGifPath){$request.icon_path=$script:padGifPath}
    $data=Call-Agent $request
    Update-PadList $data $script:padEditing $name
    Edit-Pad $padList.SelectedItem
    Notice 'Botón guardado. Disponible en Android al conectarse.'
  } catch { Show-Failure $_.Exception }
})
$padDelete.Add_Click({
  try {
    if(!$script:padEditing){return}
    if([Windows.Forms.MessageBox]::Show($form,"¿Eliminar el botón $($padName.Text)?",'Eliminar botón','YesNo','Warning','Button2') -ne 'Yes'){return}
    $data=Call-Agent @{op='pad_remove';id=$script:padEditing}
    Update-PadList $data
    Edit-Pad $null
    Notice 'Botón eliminado.'
  } catch { Show-Failure $_.Exception }
})
Edit-Pad $null
Primary $approve
Primary $qrBtn
Primary $save
$qrInfo.ForeColor=$theme.muted
function Refresh-View($data) {
  Update-PadList $data $script:padEditing
  $connection.Text='•  Agente conectado'
  $connection.ForeColor=$theme.positive
  $info.Text=$data.pc
  $pcName.Text=$data.pc
  $detail.Text="Dirección local: $($data.endpoint). El celular necesita estar en la misma red."
  $apps.Items.Clear()
  foreach($a in @($data.apps)) { if($a){ $null=$apps.Items.Add($a) } }
  $phones.Items.Clear()
  foreach($d in @($data.devices)) { if($d){ $null=$phones.Items.Add($d) } }
}
$script:installedApps=@()
$script:catalogLoaded=$false
function App-ApprovalRequest($item,[string]$name,[string]$op='pad_approve') {
  if($item.LocalExe){
    $req=@{op=$op; name=$name; target=$item.LocalExe}
    if($item.LaunchPreset){$req.launch_preset=$item.LaunchPreset}
    return $req
  }
  @{op=$op; name=$name; target=$item.AppID; installed=$true}
}
function Read-AppCatalog {
  $entries=@(Get-StartApps -ErrorAction SilentlyContinue | Where-Object { $_.AppID -match '^[A-Za-z0-9._!{}() -]{1,260}$' })
  $seen=[Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
  foreach($entry in $entries) {
    $null=$seen.Add([string]$entry.Name)
    $entry
  }
  $shell=New-Object -ComObject WScript.Shell
  try {
    foreach($root in @([Environment]::GetFolderPath('Programs'),[Environment]::GetFolderPath('CommonPrograms'))){
      if([string]::IsNullOrWhiteSpace($root) -or !(Test-Path -LiteralPath $root -PathType Container)){continue}
      foreach($link in (Get-ChildItem -LiteralPath $root -Filter '*.lnk' -Recurse -File -ErrorAction SilentlyContinue)){
        if($seen.Contains($link.BaseName)){continue}
        $shortcut=$null
        try {
          $shortcut=$shell.CreateShortcut($link.FullName)
          $exe=[Environment]::ExpandEnvironmentVariables([string]$shortcut.TargetPath)
          $arguments=([string]$shortcut.Arguments).Trim()
          if($exe -notmatch '^[a-zA-Z]:\\.*\.exe$' -or !(Test-Path -LiteralPath $exe -PathType Leaf)){continue}
          $preset=$null
          if($arguments) {
            if(([IO.Path]::GetFileName($exe) -ieq 'RiotClientServices.exe') -and $arguments -ceq '--launch-product=league_of_legends --launch-patchline=live'){
              $preset='riot_lol_live'
            } else {continue}
          }
          $null=$seen.Add($link.BaseName)
          [pscustomobject]@{Name=$link.BaseName; AppID=$null; LocalExe=$exe; LaunchPreset=$preset}
        } catch { continue }
        finally { if($shortcut){$null=[Runtime.InteropServices.Marshal]::ReleaseComObject($shortcut)} }
      }
    }
  } finally { $null=[Runtime.InteropServices.Marshal]::ReleaseComObject($shell) }
}
function Load-AppCatalog {
  $script:installedApps=@(Read-AppCatalog | Sort-Object Name)
  Filter-Apps
  $script:catalogLoaded=$true
}
function Filter-Apps {
  $catalog.BeginUpdate()
  try {
    $catalog.Items.Clear()
    foreach($a in @($script:installedApps)) {
      if($a -and $a.Name.IndexOf($search.Text,[StringComparison]::CurrentCultureIgnoreCase) -ge 0){
        $null=$catalog.Items.Add($a)
      }
    }
  } finally { $catalog.EndUpdate() }
}
function Clear-QR {
  if($qrBox.Image){ $old=$qrBox.Image; $qrBox.Image=$null; $old.Dispose() }
}
function Show-QR {
  $q=Call-Agent @{op='qr'}
  Clear-QR
  $n=[int]$q.width
  $scale=[int][Math]::Floor(250/($n+8))
  $edge=($n+8)*$scale
  $bmp=[Drawing.Bitmap]::new($edge,$edge)
  $g=[Drawing.Graphics]::FromImage($bmp)
  try {
    $g.Clear([Drawing.Color]::White)
    for($y=0;$y -lt $n;$y++){
      for($x=0;$x -lt $n;$x++){
        if($q.pixels[$y*$n+$x] -eq '1'){
          $g.FillRectangle([Drawing.Brushes]::Black,($x+4)*$scale,($y+4)*$scale,$scale,$scale)
        }
      }
    }
  } finally { $g.Dispose() }
  $qrBox.Image=$bmp
  $script:qrExpires=[DateTime]::UtcNow.AddSeconds([int]$q.ttl)
  $qrInfo.Text='Válido por 120 s'
  $timer.Start()
  Notice 'El código es de un solo uso. No lo compartas.'
}
$timer=[Windows.Forms.Timer]::new()
$timer.Interval=500
$timer.Add_Tick({
  $remaining=[Math]::Ceiling(($script:qrExpires-[DateTime]::UtcNow).TotalSeconds)
  if($remaining -le 0){$timer.Stop(); Clear-QR; $qrInfo.Text='QR vencido'}
  else { $qrInfo.Text="Válido por $remaining s" }
})
function Ask-Name($current) {
  $dialog=[Windows.Forms.Form]::new()
  try {
    $dialog.Text='Nombre en PocketDeck'
    $dialog.ClientSize=[Drawing.Size]::new(390,115)
    $dialog.StartPosition='CenterParent'
    $dialog.BackColor=$theme.shell
    $dialog.Font=$form.Font
    $dialog.AutoScaleMode=[Windows.Forms.AutoScaleMode]::Dpi
    $dialog.FormBorderStyle='FixedDialog'
    $dialog.MaximizeBox=$false
    $field=Put $dialog TextBox $current 13 16 362 30
    $field.MaxLength=64
    $field.SelectAll()
    $ok=Put $dialog Button 'Guardar' 182 64 92 32
    $cancel=Put $dialog Button 'Cancelar' 283 64 92 32
    Primary $ok
    $ok.DialogResult='OK'
    $cancel.DialogResult='Cancel'
    $dialog.AcceptButton=$ok
    $dialog.CancelButton=$cancel
    if($dialog.ShowDialog($form) -eq 'OK'){ $field.Text }
  } finally { $dialog.Dispose() }
}
$search.Add_TextChanged({ Filter-Apps })
$approve.Add_Click({
  try {
    $item=$catalog.SelectedItem
    if(-not $item){ Notice 'Selecciona una aplicación del menú Inicio.'; return }
    $name=Ask-Name $item.Name
    if($null -ne $name){
      Refresh-View (Call-Agent (App-ApprovalRequest $item $name 'add'))
      Notice 'Aplicación autorizada. Ya aparece en el editor de botones de Android.'
    }
  } catch { Show-Failure $_.Exception }
})
$browse.Add_Click({
  $pick=[Windows.Forms.OpenFileDialog]::new()
  try {
    $pick.Title='Elige el programa que quieres autorizar'
    $pick.Filter='Aplicaciones (*.exe)|*.exe'
    $pick.CheckFileExists=$true
    if($pick.ShowDialog($form) -ne 'OK'){ return }
    $name=Ask-Name ([IO.Path]::GetFileNameWithoutExtension($pick.FileName))
    if($null -ne $name){
      Refresh-View (Call-Agent @{op='add'; name=$name; target=$pick.FileName})
      Notice 'Aplicación autorizada.'
    }
  } catch { Show-Failure $_.Exception } finally { $pick.Dispose() }
})
$rename.Add_Click({
  try {
    $item=$apps.SelectedItem
    if(-not $item){ Notice 'Selecciona una aplicación autorizada.'; return }
    $name=Ask-Name $item.name
    if($null -ne $name){ Refresh-View (Call-Agent @{op='rename'; id=$item.id; name=$name}); Notice 'Nombre actualizado.' }
  } catch { Show-Failure $_.Exception }
})
$remove.Add_Click({
  try {
    $item=$apps.SelectedItem
    if(-not $item){ Notice 'Selecciona una aplicación autorizada.'; return }
    Refresh-View (Call-Agent @{op='remove'; id=$item.id})
    Notice 'Permiso retirado. No se desinstaló la aplicación.'
  } catch { Show-Failure $_.Exception }
})
$save.Add_Click({
  try { Refresh-View (Call-Agent @{op='pc_name'; name=$pcName.Text}); Notice 'Nombre del PC guardado.' }
  catch { Show-Failure $_.Exception }
})
$qrBtn.Add_Click({ try { Show-QR } catch { Show-Failure $_.Exception } })
$refresh.Add_Click({ try { Refresh-View (Call-Agent @{op='status'}); Notice 'Lista actualizada.' } catch { Show-Failure $_.Exception } })
$revoke.Add_Click({
  try {
    $item=$phones.SelectedItem
    if(-not $item){ Notice 'Selecciona el teléfono que quieres revocar.'; return }
    if([Windows.Forms.MessageBox]::Show($form,"¿Quitar acceso a $($item.name)?",'Revocar teléfono','YesNo','Warning') -ne 'Yes'){return}
    Refresh-View (Call-Agent @{op='revoke'; id=$item.id})
    Notice 'Acceso revocado.'
  } catch { Show-Failure $_.Exception }
})
$ownerWatch=[Windows.Forms.Timer]::new()
$ownerWatch.Interval=1000
$ownerProcess=$null
if($env:POCKETDECK_AGENT_PID){
  try {
    $ownerProcess=[Diagnostics.Process]::GetProcessById([int]$env:POCKETDECK_AGENT_PID)
    $null=$ownerProcess.Handle
    $ownerWatch.Add_Tick({
      if(-not $script:panelClosing -and ($script:agentDisconnected -or $ownerProcess.HasExited)){
        $script:panelClosing=$true
        $ownerWatch.Stop()
        $form.Close()
      }
    })
    $ownerWatch.Start()
  } catch { $ownerProcess=$null }
}
$scheduleTimer=[Windows.Forms.Timer]::new()
$scheduleTimer.Interval=850
$scheduleTimer.Add_Tick({try {$null=Call-Agent @{op='studio_schedule_tick'}} catch {$scheduleTimer.Stop()}})
$form.Add_Shown({
  $form.Activate()
  try {
    Refresh-View (Call-Agent @{op='status'})
    $null=Call-Agent @{op='studio_schedule_tick'}
    $scheduleTimer.Start()
    if($env:POCKETDECK_QR -eq '1'){ Select-Page 3; Show-QR }
  } catch { Show-Failure $_.Exception }
})
$form.Add_FormClosed({
  $script:panelClosing=$true
  $scheduleTimer.Stop(); $ownerWatch.Stop(); $phoneDeckTimer.Stop(); $timer.Stop()
  if(-not $script:agentDisconnected -and $ownerProcess -and -not $ownerProcess.HasExited){
    try {$null=Call-Agent @{op='studio_schedule_stop'}} catch {}
  }
  Clear-QR
  $scheduleTimer.Dispose(); $timer.Dispose(); $ownerWatch.Dispose(); $phoneDeckTimer.Dispose()
  if($ownerProcess){$ownerProcess.Dispose()}
})
Select-Page 0
[Windows.Forms.Application]::Run($form)
