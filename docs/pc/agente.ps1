# Rastro para Windows. Registra o app em primeiro plano e o tempo de uso.
# Nao grava o que voce digita, nem o titulo das janelas. O titulo so e lido na hora para reconhecer o site.
$ErrorActionPreference = 'Stop'
$pasta = Join-Path $env:LOCALAPPDATA 'Rastro'
$cfg = Get-Content (Join-Path $pasta 'config.json') -Raw | ConvertFrom-Json
$fila = Join-Path $pasta 'fila.json'
$unico = New-Object System.Threading.Mutex($false, 'RastroAgente')
try { if (-not $unico.WaitOne(0)) { exit } } catch [System.Threading.AbandonedMutexException] { }
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Add-Type @'
using System; using System.Text; using System.Runtime.InteropServices;
public static class Janela {
  [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint p);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  [StructLayout(LayoutKind.Sequential)] struct LII { public uint cb; public uint t; }
  [DllImport("user32.dll")] static extern bool GetLastInputInfo(ref LII l);
  public static uint Pid() { uint p; GetWindowThreadProcessId(GetForegroundWindow(), out p); return p; }
  public static string Titulo() { var s = new StringBuilder(512); GetWindowText(GetForegroundWindow(), s, 512); return s.ToString(); }
  public static uint Parado() { var l = new LII(); l.cb = 8; GetLastInputInfo(ref l); return unchecked((uint)Environment.TickCount - l.t); }
}
'@
$navegadores = 'chrome','msedge','firefox','brave','opera','vivaldi'
$sites = @(
  @('Claude','web:claude','Claude','ia'), @('ChatGPT','web:chatgpt','ChatGPT','ia'), @('Gemini','web:gemini','Gemini','ia'),
  @('AI Studio','web:aistudio','Google AI Studio','ia'), @('Grok','web:grok','Grok','ia'), @('Perplexity','web:perplexity','Perplexity','ia'),
  @('DeepSeek','web:deepseek','DeepSeek','ia'), @('Copilot','web:copilot','Copilot','ia'),
  @('YouTube','web:youtube','YouTube','redes'), @('Instagram','web:instagram','Instagram','redes'), @('WhatsApp','web:whatsapp','WhatsApp','redes'),
  @('LinkedIn','web:linkedin','LinkedIn','redes'), @('Pinterest','web:pinterest','Pinterest','redes'),
  @('GitHub','web:github','GitHub','trabalho'), @('Vercel','web:vercel','Vercel','trabalho'), @('Gmail','web:gmail','Gmail','trabalho'))
$apps = @{
  'claude'=@('Claude','ia'); 'chatgpt'=@('ChatGPT','ia'); 'code'=@('VS Code','trabalho'); 'cursor'=@('Cursor','trabalho'); 'excel'=@('Excel','trabalho')
  'winword'=@('Word','trabalho'); 'ms-teams'=@('Teams','trabalho'); 'outlook'=@('Outlook','trabalho'); 'olk'=@('Outlook','trabalho'); 'blender'=@('Blender','trabalho')
  'blockbench'=@('Blockbench','trabalho'); 'windowsterminal'=@('Terminal','trabalho'); 'powershell'=@('PowerShell','trabalho')
  'genshinimpact'=@('Genshin Impact','jogos'); 'yuanshen'=@('Genshin Impact','jogos'); 'zenlesszonezero'=@('Zenless Zone Zero','jogos'); 'trackmania'=@('Trackmania','jogos')
  'minecraft.windows'=@('Minecraft','jogos'); 'robloxplayerbeta'=@('Roblox','jogos'); 'steam'=@('Steam','jogos'); 'whatsapp'=@('WhatsApp','redes'); 'spotify'=@('Spotify','outros')
}
$ignorar = 'lockapp','logonui','searchhost','shellexperiencehost','startmenuexperiencehost','idle'
function Agora { [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() }
function Atual {
  if ([Janela]::Parado() -gt 180000) { return $null }
  try { $p = Get-Process -Id ([int][Janela]::Pid()) } catch { return $null }
  $n = $p.ProcessName.ToLower()
  if ($ignorar -contains $n) { return $null }
  if ($n -eq 'explorer') { return @{ app='pc:explorer'; nome='Explorador de Arquivos'; categoria='outros' } }
  $t = [Janela]::Titulo()
  if ($navegadores -contains $n) {
    foreach ($s in $sites) { if ($t -match ('\b' + [regex]::Escape($s[0]) + '\b')) { return @{ app=$s[1]; nome=$s[2]; categoria=$s[3] } } }
    return @{ app="pc:$n"; nome=(Get-Culture).TextInfo.ToTitleCase($n); categoria='outros' }
  }
  if (($n -eq 'javaw' -or $n -eq 'applicationframehost') -and $t -match 'Minecraft') { return @{ app='pc:minecraft'; nome='Minecraft'; categoria='jogos' } }
  if ($apps.ContainsKey($n)) { return @{ app="pc:$n"; nome=$apps[$n][0]; categoria=$apps[$n][1] } }
  return @{ app="pc:$n"; nome=$p.ProcessName; categoria='outros' }
}
$pend = New-Object System.Collections.ArrayList
if (Test-Path $fila) { try { $lido = Get-Content $fila -Raw | ConvertFrom-Json; foreach ($x in $lido) { if ($x) { [void]$pend.Add($x) } } } catch { } }
$avisados = @{}; $cur = $null; $envio = 0; $ultimo = Agora
function Aviso($texto) {
  Add-Type -AssemblyName System.Windows.Forms, System.Drawing
  $b = New-Object System.Windows.Forms.NotifyIcon; $b.Icon = [System.Drawing.SystemIcons]::Information; $b.Visible = $true
  $b.ShowBalloonTip(8000, 'Rastro', $texto, 'Info'); Start-Sleep 8; $b.Dispose()
}
while ($true) {
  $t = Agora
  # O PC dormiu? Fecha a sessao no ultimo instante visto.
  if ($cur -and ($t - $ultimo) -gt 60000) { $cur.fim = $ultimo; [void]$pend.Add($cur); $cur = $null }
  $ultimo = $t; $a = Atual
  if ($cur -and (-not $a -or $a.app -ne $cur.app)) { $cur.fim = $t; if ($cur.fim - $cur.inicio -ge 2000) { [void]$pend.Add($cur) }; $cur = $null }
  if ($a -and -not $cur) { $cur = @{ app=$a.app; nome=$a.nome; categoria=$a.categoria; inicio=$t; fim=$t } }
  if ($cur) { $cur.fim = $t }
  if ($t - $envio -gt 15000) {
    $envio = $t
    $lote = @($pend | Select-Object -First 500); $todos = @($lote); if ($cur) { $todos += $cur }
    $corpo = @{ token=$cfg.token; sessoes=$todos; agora=$(if ($cur) { @{ app=$cur.app; nome=$cur.nome; desde=$cur.inicio } } else { @{} }) } | ConvertTo-Json -Depth 5 -Compress
    try {
      $r = Invoke-RestMethod -Method Post -TimeoutSec 15 -Uri "$($cfg.url)/rest/v1/rpc/registrar" -Headers @{ apikey=$cfg.chave } -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($corpo))
      if ($lote.Count) { $pend.RemoveRange(0, $lote.Count) }
      foreach ($m in $r.avisos) { $k = "$($m.alvo) $((Get-Date).ToString('yyyyMMdd'))"; if (-not $avisados[$k]) { $avisados[$k] = $true; $nm = if ($m.alvo -eq 'ia') { 'IA' } else { $m.alvo }; Aviso "Voce chegou a $($m.minutos) min de $nm hoje. O limite era $($m.limite)." } }
    } catch { }
    ConvertTo-Json -InputObject @($pend) -Depth 4 -Compress | Set-Content $fila -Encoding UTF8
  }
  Start-Sleep -Seconds 3
}
