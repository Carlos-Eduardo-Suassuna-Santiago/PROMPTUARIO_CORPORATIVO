$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
$original = Join-Path (Split-Path $path) 'run-all-tests.ps1.bak'
if (-not (Test-Path $original)) { throw "Backup original não encontrado: $original" }
Copy-Item $original $path -Force
Copy-Item $path ($path + '.before-clean-rebuild.bak') -Force

$text = [IO.File]::ReadAllText($path)
$text = $text -replace '\$svc:', '${svc}:'
$nl = [Environment]::NewLine

function Replace-Between([string]$source, [string]$start, [string]$end, [string]$replacement) {
    $a = $source.IndexOf($start)
    if ($a -lt 0) { throw "Marcador inicial não encontrado: $start" }
    $b = $source.IndexOf($end, $a + $start.Length)
    if ($b -lt 0) { throw "Marcador final não encontrado: $end" }
    return $source.Substring(0, $a) + $replacement + $source.Substring($b)
}

$text = Replace-Between $text '    if (-not $allOk) {' 'function Start-Infrastructure {' (@(
    '    if (-not $allOk) {'
    '        Write-WarningMsg "Nem todos os pré-requisitos estão disponíveis."'
    '        if ($FailFast) { throw "Pré-requisitos ausentes" }'
    '    }'
    '}'
    ''
    'function Start-Infrastructure {'
) -join $nl)

$text = Replace-Between $text 'function Stop-Infrastructure {' 'function Run-JavaUnitTests {' (@(
    'function Stop-Infrastructure {'
    '    Write-Section "PARANDO INFRAESTRUTURA"'
    '    Push-Location $JavaRoot'
    '    try {'
    '        & docker compose down --remove-orphans 2>$null | Out-Null'
    '        Write-Success "Infraestrutura parada."'
    '    } finally {'
    '        Pop-Location'
    '    }'
    '}'
    ''
    'function Run-JavaUnitTests {'
) -join $nl)

$text = Replace-Between $text 'function Run-JavaIntegrationTests {' 'function Run-PythonTests {' (@(
    'function Run-JavaIntegrationTests {'
    '    param([string]$ServiceFilter)'
    '    Write-Section "EXECUTANDO TESTES DE INTEGRAÇÃO JAVA"'
    '    $modules = @(''iam-service'', ''patient-clinical-service'', ''gateway'', ''reporting-service'', ''backup-service'')'
    '    if ($ServiceFilter -ne ''all'') { $modules = @($ServiceFilter) }'
    '    foreach ($module in $modules) {'
    '        $modulePath = Join-Path $JavaRoot $module'
    '        if (-not (Test-Path (Join-Path $modulePath ''pom.xml''))) { Write-WarningMsg "Módulo Java não encontrado: $module"; continue }'
    '        $exitCode = Invoke-External -File ''mvn'' -Arguments @(''verify'', ''-B'', ''-DfailIfNoTests=false'') -WorkingDirectory $modulePath -AllowFailure'
    '        $status = if ($exitCode -eq 0) { ''PASS'' } else { ''FAIL'' }'
    '        $Global:TestSummary += @{ Suite = ''Java Integration''; Module = $module; Status = $status; ExitCode = $exitCode; Timestamp = Get-Date }'
    '        if ($exitCode -ne 0) { $Global:ExitCode = 1; if ($FailFast) { break } }'
    '    }'
    '}'
    ''
    'function Run-PythonTests {'
) -join $nl)

$text = Replace-Between $text 'function Run-FrontendTests {' 'function Run-SmokeTests {' (@(
    'function Run-FrontendTests {'
    '    Write-Section "EXECUTANDO TESTES FRONTEND"'
    '    if (-not (Test-Path (Join-Path $FrontendRoot ''package.json''))) { Write-WarningMsg "Frontend não encontrado"; return }'
    '    Push-Location $FrontendRoot'
    '    try {'
    '        Invoke-External -File ''npm'' -Arguments @(''ci'') -WorkingDirectory $FrontendRoot -AllowFailure | Out-Null'
    '        $testExit = Invoke-External -File ''npm'' -Arguments @(''run'', ''test'') -WorkingDirectory $FrontendRoot -AllowFailure'
    '        $status = if ($testExit -eq 0) { ''PASS'' } else { ''FAIL'' }'
    '        $Global:TestSummary += @{ Suite = ''Frontend Unit''; Module = ''frontend''; Status = $status; ExitCode = $testExit; Timestamp = Get-Date }'
    '        if ($testExit -ne 0) { $Global:ExitCode = 1 }'
    '    } finally { Pop-Location }'
    '}'
    ''
    'function Run-SmokeTests {'
) -join $nl)

$main = @(
    'try {'
    '    Test-Prerequisites'
    '    Setup-Environment'
    '    if ($Mode -in @(''unit'', ''all'') -and $Language -in @(''java'', ''all'')) { Run-JavaUnitTests -ServiceFilter $Service }'
    '    if ($Mode -in @(''unit'', ''all'') -and $Language -in @(''python'', ''all'')) { Run-PythonTests }'
    '    if ($Mode -in @(''unit'', ''all'') -and $Language -in @(''frontend'', ''all'')) { Run-FrontendTests }'
    '    if ($Mode -in @(''integration'', ''all'') -and $Language -in @(''java'', ''all'')) { Start-Infrastructure; try { Run-JavaIntegrationTests -ServiceFilter $Service } finally { if ($CleanUp) { Stop-Infrastructure } } }'
    '    if ($Mode -in @(''smoke'', ''e2e'', ''all'')) { Start-Infrastructure; try { Run-SmokeTests } finally { if ($CleanUp) { Stop-Infrastructure } } }'
    '    Generate-Report'
    '    exit $Global:ExitCode'
    '} catch {'
    '    Write-ErrorMsg "Erro crítico durante a execução: $($_.Exception.Message)"'
    '    $Global:ExitCode = 1'
    '    Generate-Report'
    '    exit $Global:ExitCode'
    '}'
) -join $nl

$report = @(
    'function Generate-Report {'
    '    $EndTime = Get-Date'
    '    $Duration = ($EndTime - $Global:StartTime).TotalSeconds'
    '    $reportPath = Join-Path $ResultsPath ''test-summary.json'''
    '    $report = @{ repository = $RepositoryRoot; startTime = $Global:StartTime.ToString(''o''); endTime = $EndTime.ToString(''o''); durationSeconds = $Duration; overallStatus = if ($Global:ExitCode -eq 0) { ''PASS'' } else { ''FAIL'' }; totalSuites = $Global:TestSummary.Count; suites = $Global:TestSummary }'
    '    $report | ConvertTo-Json -Depth 10 | Out-File -FilePath $reportPath -Encoding utf8'
    '    $txtReport = Join-Path $ResultsPath ''test-summary.txt'''
    '    $report | Out-String | Out-File -FilePath $txtReport -Encoding utf8'
    '}'
    ''
) -join $nl

$g = $text.IndexOf('function Generate-Report {')
if ($g -lt 0) { throw 'Generate-Report não localizado.' }
$text = $text.Substring(0, $g) + $report + $main
[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Script reconstruído a partir do backup original.'
