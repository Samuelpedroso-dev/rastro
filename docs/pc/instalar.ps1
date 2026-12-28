# Instala o agente do Rastro so para o seu usuario. Use o comando pronto que o painel mostra em Aparelhos.
if (-not $env:RASTRO_TOKEN -or -not $env:RASTRO_URL -or -not $env:RASTRO_CHAVE) { Write-Host 'Copie o comando completo na tela Aparelhos do painel.'; return }
$pasta = Join-Path $env:LOCALAPPDATA 'Rastro'; New-Item -ItemType Directory -Force $pasta | Out-Null
Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" | Where-Object { $_.CommandLine -like '*Rastro\agente.ps1*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
Invoke-WebRequest 'https://samuelpedroso-dev.github.io/rastro/pc/agente.ps1' -OutFile (Join-Path $pasta 'agente.ps1') -UseBasicParsing
@{ url=$env:RASTRO_URL; chave=$env:RASTRO_CHAVE; token=$env:RASTRO_TOKEN } | ConvertTo-Json | Set-Content (Join-Path $pasta 'config.json') -Encoding UTF8
$arg = "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$pasta\agente.ps1`""
$s = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Startup')) 'Rastro.lnk'))
$s.TargetPath = 'powershell.exe'; $s.Arguments = $arg; $s.WindowStyle = 7; $s.Save()
Start-Process powershell.exe -ArgumentList $arg -WindowStyle Hidden
Write-Host 'Pronto. O Rastro ja esta registrando este PC e abre sozinho com o Windows.'
