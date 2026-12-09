$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $path ($path + '.before-central-python-fix.bak') -Force

$text = [IO.File]::ReadAllText($path)
$old = "Invoke-External -File 'pytest' -Arguments `$args -WorkingDirectory `$backendRoot"
$new = "Invoke-External -File 'pytest' -Arguments `$args -WorkingDirectory `$RepositoryRoot"
if (-not $text.Contains($old)) { throw 'Chamada da suíte Python centralizada não localizada.' }
$text = $text.Replace($old, $new)
[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Runner Python centralizado ajustado para a raiz do repositório.'
