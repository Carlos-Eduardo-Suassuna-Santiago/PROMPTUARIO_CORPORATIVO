$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item -LiteralPath $path -Destination ($path + '.before-truncated-functions-fix.bak') -Force

$lines = [System.Collections.Generic.List[string]]::new(
    [System.IO.File]::ReadAllLines($path)
)

function Insert-LinesBefore([int]$lineNumber, [string[]]$newLines) {
    $index = $lineNumber - 1
    for ($j = $newLines.Count - 1; $j -ge 0; $j--) {
        $lines.Insert($index, $newLines[$j])
    }
}

Insert-LinesBefore 219 @(
    '        $status = if ($exitCode -eq 0) { ''PASS'' } else { ''FAIL'' }'
    '        $Global:TestSummary += @{'
    '            Suite = ''Java Integration'''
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
)

Insert-LinesBefore 152 @(
    '        Write-Host "  Parando containers..." -ForegroundColor Gray'
    '        & docker compose down --remove-orphans 2>$null | Out-Null'
    '    } finally {'
    '        Pop-Location'
    '    }'
    '}'
    ''
)

Insert-LinesBefore 117 @(
    '        if (-not $allOk) {'
    '            Write-WarningMsg "Um ou mais pré-requisitos não estão disponíveis."'
    '        }'
    '    }'
    '}'
    ''
)

[System.IO.File]::WriteAllLines($path, $lines, [System.Text.UTF8Encoding]::new($false))
Write-Host 'Funções truncadas reconstruídas. Backup criado em run-all-tests.ps1.before-truncated-functions-fix.bak'
