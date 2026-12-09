$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item -LiteralPath $path -Destination ($path + '.before-brace-498-fix.bak') -Force

$lines = [System.Collections.Generic.List[string]]::new(
    [System.IO.File]::ReadAllLines($path)
)
$index = 497
if ($lines.Count -le $index) { throw 'O arquivo tem menos de 498 linhas.' }
$lines.RemoveAt($index)
[System.IO.File]::WriteAllLines($path, $lines, [System.Text.UTF8Encoding]::new($false))
Write-Host 'Chave extra removida. Backup criado em run-all-tests.ps1.before-brace-498-fix.bak'
