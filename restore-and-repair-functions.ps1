$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
$backup = Join-Path (Split-Path $path) 'run-all-tests.ps1.before-truncated-functions-fix.bak'
if (-not (Test-Path $backup)) { throw "Backup não encontrado: $backup" }
Copy-Item -LiteralPath $backup -Destination $path -Force
Copy-Item -LiteralPath $path -Destination ($path + '.before-marker-repair.bak') -Force

$nl = [Environment]::NewLine
$text = [System.IO.File]::ReadAllText($path)

$old = '    if (-not $allOk) {' + $nl + 'function Start-Infrastructure {'
$new = @(
    '    if (-not $allOk) {'
    '        Write-WarningMsg "Nem todos os pré-requisitos estão disponíveis. Instale as ferramentas faltantes antes de continuar."'
    '        if ($FailFast) { throw "Pré-requisitos ausentes" }'
    '    }'
    '}'
    ''
    'function Start-Infrastructure {'
) -join $nl
if (-not $text.Contains($old)) { throw 'Bloco Test-Prerequisites não localizado.' }
$text = $text.Replace($old, $new)

$old = '    Push-Location $JavaRoot' + $nl + 'function Run-JavaUnitTests {'
$new = @(
    '    Push-Location $JavaRoot'
    '    try {'
    '        Write-Host "  Parando containers..." -ForegroundColor Gray'
    '        & docker compose down --remove-orphans 2>$null | Out-Null'
    '        Write-Success "Infraestrutura parada."'
    '    } finally {'
    '        Pop-Location'
    '    }'
    '}'
    ''
    'function Run-JavaUnitTests {'
) -join $nl
if (-not $text.Contains($old)) { throw 'Bloco Stop-Infrastructure não localizado.' }
$text = $text.Replace($old, $new)

$old = "        `$exitCode = Invoke-External -File 'mvn' -Arguments `$args -WorkingDirectory `$modulePath -AllowFailure" + $nl + 'function Run-PythonTests {'
$new = @(
    "        `$exitCode = Invoke-External -File 'mvn' -Arguments `$args -WorkingDirectory `$modulePath -AllowFailure"
    ''
    "        `$status = if (`$exitCode -eq 0) { 'PASS' } else { 'FAIL' }"
    '        $Global:TestSummary += @{'
    "            Suite = 'Java Integration'"
    '            Module = $module'
    '            Status = $status'
    '            ExitCode = $exitCode'
    '            Timestamp = Get-Date'
    '        }'
    ''
    '        if ($exitCode -ne 0) {'
    '            Write-ErrorMsg "Testes de integração Java falharam para $module (código $exitCode)"'
    '            $Global:ExitCode = 1'
    '            if ($FailFast) { break }'
    '        } else {'
    '            Write-Success "Testes de integração Java passaram para $module"'
    '        }'
    '    }'
    '}'
    ''
    'function Run-PythonTests {'
) -join $nl
if (-not $text.Contains($old)) { throw 'Bloco Run-JavaIntegrationTests não localizado.' }
$text = $text.Replace($old, $new)

[System.IO.File]::WriteAllText($path, $text, [System.Text.UTF8Encoding]::new($false))
Write-Host 'Backup restaurado e funções reconstruídas por marcadores.'
