$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $path ($path + '.before-verbose-fix.bak') -Force

$text = [IO.File]::ReadAllText($path)
$text = [regex]::Replace($text, '\$Verbose\b', '$VerboseOutput')

[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Parâmetro interno Verbose renomeado para VerboseOutput.'
