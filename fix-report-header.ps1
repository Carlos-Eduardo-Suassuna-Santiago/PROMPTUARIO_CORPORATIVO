$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item -LiteralPath $path -Destination ($path + '.before-report-header-fix.bak') -Force

$lines = [System.Collections.Generic.List[string]]::new(
    [System.IO.File]::ReadAllLines($path)
)

$start = -1
$foreach = -1
for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($start -lt 0 -and $lines[$i] -match '\$content\s*=\s*@"') { $start = $i }
    if ($start -ge 0 -and $lines[$i] -match '^\s*foreach \(\$suite in \$Global:TestSummary\)') { $foreach = $i; break }
}

if ($start -lt 0 -or $foreach -lt 0) { throw 'Não foi localizado o cabeçalho do relatório e o foreach.' }

$replacement = @(
    '    $content = @('
    '        ''================================================================================'''
    '        ''  RELATORIO DE TESTES - PRONTUARIO DSD'''
    '        ''================================================================================'''
    '        "  Data/Hora Inicio: $($Global:StartTime)"'
    '        "  Data/Hora Termino: $EndTime"'
    '        "  Duracao: $([math]::Round($Duration, 2)) segundos"'
    '        "  Status Geral: $($report.overallStatus)"'
    '        "  Total de Suites: $($report.totalSuites)"'
    '        "  Suites Aprovadas: $($report.passedSuites)"'
    '        "  Suites com Falha: $($report.failedSuites)"'
    '        '''''
    '        ''--------------------------------------------------------------------------------'''
    '        ''  DETALHE POR SUITE'''
    '        ''--------------------------------------------------------------------------------'''
    '    ) -join [Environment]::NewLine'
    ''
) 

$newLines = [System.Collections.Generic.List[string]]::new()
for ($i = 0; $i -lt $start; $i++) { [void]$newLines.Add($lines[$i]) }
foreach ($line in $replacement) { [void]$newLines.Add($line) }
for ($i = $foreach; $i -lt $lines.Count; $i++) { [void]$newLines.Add($lines[$i]) }

[System.IO.File]::WriteAllLines($path, $newLines, [System.Text.UTF8Encoding]::new($false))
Write-Host 'Cabeçalho do relatório corrigido. Backup criado em run-all-tests.ps1.before-report-header-fix.bak'
