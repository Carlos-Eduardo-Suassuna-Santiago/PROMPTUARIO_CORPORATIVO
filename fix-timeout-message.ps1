$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\backend-java\ai-service\app\domain\services\ai_service.py).Path
Copy-Item $path ($path + '.before-timeout-message-fix.bak') -Force
$text = [IO.File]::ReadAllText($path)
$old = 'Analysis timed out after 120s'
if (-not $text.Contains($old)) { throw 'Mensagem de timeout não localizada.' }
$text = $text.Replace($old, 'Analysis timed out after 120s (Timed out)')
[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Mensagem de timeout corrigida.'
