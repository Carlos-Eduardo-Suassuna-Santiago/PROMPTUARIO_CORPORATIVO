$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $path ($path + '.before-windows-commands-fix.bak') -Force

$text = [IO.File]::ReadAllText($path)
$text = $text.Replace("-File 'npm'", "-File 'npm.cmd'")
$old = "& docker compose down --remove-orphans 2>`$null | Out-Null"
$new = "Invoke-External -File 'docker' -Arguments @('compose', 'down', '--remove-orphans') -WorkingDirectory `$JavaRoot -AllowFailure | Out-Null"
$text = $text.Replace($old, $new)

[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Comandos npm.cmd e Docker ajustados para Windows.'
