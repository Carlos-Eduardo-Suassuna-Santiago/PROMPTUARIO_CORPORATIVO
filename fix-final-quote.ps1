$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item -LiteralPath $path -Destination ($path + '.before-final-quote-fix.bak') -Force

$lines = [System.Collections.Generic.List[string]]::new(
    [System.IO.File]::ReadAllLines($path)
)

if ($lines.Count -lt 458) { throw 'O script tem menos de 458 linhas.' }

$lines[457] = '        Write-Host "ALGUNS TESTES FALHARAM. Consulte o relatório em: $ResultsPath" -ForegroundColor Red'

[System.IO.File]::WriteAllLines(
    $path,
    $lines,
    [System.Text.UTF8Encoding]::new($false)
)

Write-Host 'Linha 458 corrigida. Backup criado em run-all-tests.ps1.before-final-quote-fix.bak'
