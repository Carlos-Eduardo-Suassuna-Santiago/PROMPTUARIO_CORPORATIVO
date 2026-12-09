# ==============================================================================
# run-all-tests.ps1 - Execução completa de testes para o hermees agent
# Projeto: PROMPTUARIO DSD - Promptuario Backend
# Uso: pwsh -ExecutionPolicy Bypass -File run-all-tests.ps1
# ==============================================================================

[CmdletBinding()]
param(
    [ValidateSet('unit', 'integration', 'e2e', 'all')]
    [string]$Mode = 'all',

    [ValidateSet('all', 'java', 'python', 'frontend')]
    [string]$Language = 'all',

    [string]$Service = 'all',

    [switch]$Coverage,
    [switch]$FailFast,
    [switch]$CleanUp,
    [switch]$VerboseOutput,
    [string]$OutputDirectory = 'test-results',
    [string]$GitHubToken = ''
)

$ErrorActionPreference = 'Stop'
$RepositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '.')).Path
$JavaRoot = Join-Path $RepositoryRoot 'backend-java'
$PythonRoot = Join-Path $RepositoryRoot 'backend'
$FrontendRoot = Join-Path $RepositoryRoot 'frontend'
$TestsRoot = Join-Path $RepositoryRoot 'tests'

$Timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$ResultsRoot = Join-Path $RepositoryRoot $OutputDirectory
$ResultsPath = Join-Path $ResultsRoot "run-$Timestamp"
New-Item -ItemType Directory -Path $ResultsPath -Force | Out-Null

$Global:ExitCode = 0
$Global:TestSummary = @()
$Global:StartTime = Get-Date

function Write-Section {
    param([string]$Title)
    Write-Host "`n================================================================================" -ForegroundColor Cyan
    Write-Host "  $Title" -ForegroundColor Cyan
    Write-Host "================================================================================`n" -ForegroundColor Cyan
}

function Write-Success {
    param([string]$Message)
    Write-Host "  [OK] $Message" -ForegroundColor Green
}

function Write-WarningMsg {
    param([string]$Message)
    Write-Host "  [WARN] $Message" -ForegroundColor Yellow
}

function Write-ErrorMsg {
    param([string]$Message)
    Write-Host "  [ERRO] $Message" -ForegroundColor Red
}

function Invoke-External {
    param([string]$File, [string[]]$Arguments, [string]$WorkingDirectory, [switch]$AllowFailure)

    Push-Location $WorkingDirectory
    try {
        $cmdDisplay = "$File $($Arguments -join ' ')"
        Write-Host "  > $cmdDisplay" -ForegroundColor DarkCyan
        if ($VerboseOutput) { Write-Host "    cwd: $WorkingDirectory" -ForegroundColor Gray }

        $process = Start-Process -FilePath $File -ArgumentList $Arguments -WorkingDirectory $WorkingDirectory -RedirectStandardOutput "$ResultsPath/stdout-$([guid]::NewGuid()).txt" -RedirectStandardError "$ResultsPath/stderr-$([guid]::NewGuid()).txt" -Wait -PassThru -NoNewWindow

        if ($process.ExitCode -ne 0 -and -not $AllowFailure) {
            throw "Comando falhou com código $($process.ExitCode): $File"
        }
        return $process.ExitCode
    } catch {
        if (-not $AllowFailure) { throw }
        Write-WarningMsg "Comando falhou (permitido): $_.Exception.Message"
        return 1
    } finally {
        Pop-Location
    }
}
function Test-Prerequisites {
    Write-Section "VERIFICANDO PRÉ-REQUISITOS"

    $checks = @(
        @{ Name = 'Docker'; Command = 'docker'; Args = @('version') },
        @{ Name = 'Docker Compose'; Command = 'docker'; Args = @('compose', 'version') },
        @{ Name = 'Java'; Command = 'java'; Args = @('-version') },
        @{ Name = 'Maven'; Command = 'mvn'; Args = @('-version') },
        @{ Name = 'Python'; Command = 'python'; Args = @('--version') },
        @{ Name = 'pytest'; Command = 'pytest'; Args = @('--version') },
        @{ Name = 'Node.js'; Command = 'node'; Args = @('--version') },
        @{ Name = 'npm'; Command = 'npm'; Args = @('--version') }
    )

    $allOk = $true
    foreach ($check in $checks) {
        try {
            $result = Invoke-External -File $check.Command -Arguments $check.Args -WorkingDirectory $RepositoryRoot -AllowFailure
            if ($result -eq 0) {
                Write-Success "$($check.Name) disponível"
            } else {
                Write-WarningMsg "$($check.Name) não encontrado ou falhou"
                $allOk = $false
            }
        } catch {
            Write-WarningMsg "$($check.Name) não encontrado: $($_.Exception.Message)"
            $allOk = $false
        }
    }

    if (-not $allOk) {
        Write-WarningMsg "Nem todos os prÃ©-requisitos estÃ£o disponÃ­veis."
        if ($FailFast) { throw "PrÃ©-requisitos ausentes" }
    }
}

function Start-Infrastructure {
    Write-Section "INICIANDO INFRAESTRUTURA (DOCKER COMPOSE)"

    Push-Location $JavaRoot
    try {
        Write-Host "  Parando containers existentes..." -ForegroundColor Gray
        Invoke-External -File 'docker' -Arguments @('compose', 'down', '--remove-orphans') -WorkingDirectory $JavaRoot -AllowFailure | Out-Null

        Write-Host "  Iniciando infraestrutura..." -ForegroundColor Cyan
        $exitCode = Invoke-External -File 'docker' -Arguments @('compose', 'up', '-d', '--build', 'db-iam', 'db-patient-clinical', 'db-reporting', 'db-ai', 'redis', 'rabbitmq', 'minio', 'iam-service', 'gateway', 'ai-service', 'patient-clinical-service', 'reporting-service', 'backup-service') -WorkingDirectory $JavaRoot -AllowFailure

        if ($exitCode -ne 0) {
            Write-WarningMsg "Falha ao iniciar infraestrutura. Verifique se o Docker está rodando."
        }

        Write-Host "  Aguardando serviços ficarem saudáveis (30s)..." -ForegroundColor Gray
        Start-Sleep -Seconds 30

        Write-Host "  Verificando health checks..." -ForegroundColor Gray
        $services = @('db-iam', 'db-patient-clinical', 'db-reporting', 'db-ai', 'redis', 'rabbitmq', 'minio', 'iam-service', 'gateway', 'ai-service', 'patient-clinical-service', 'reporting-service', 'backup-service')
        foreach ($svc in $services) {
            $status = & docker compose ps --format json $svc 2>$null | ConvertFrom-Json -ErrorAction SilentlyContinue
            if ($status) {
                Write-Success "Serviço ${svc}: $($status.Status)"
            }
        }
    } finally {
        Pop-Location
    }
}

function Stop-Infrastructure {
    Write-Section "PARANDO INFRAESTRUTURA"
    Push-Location $JavaRoot
    try {
        Invoke-External -File 'docker' -Arguments @('compose', 'down', '--remove-orphans') -WorkingDirectory $JavaRoot -AllowFailure | Out-Null
        Write-Success "Infraestrutura parada."
    } finally {
        Pop-Location
    }
}

function Run-JavaUnitTests {
    param([string]$ServiceFilter)

    Write-Section "EXECUTANDO TESTES UNITÁRIOS JAVA (MAVEN)"

    $modules = @('iam-service', 'patient-clinical-service', 'gateway', 'reporting-service', 'backup-service')
    if ($ServiceFilter -ne 'all') { $modules = @($ServiceFilter) }

    foreach ($module in $modules) {
        $modulePath = Join-Path $JavaRoot $module
        $pomFile = Join-Path $modulePath 'pom.xml'

        if (-not (Test-Path $pomFile)) {
            Write-WarningMsg "Módulo Java não encontrado: $module"
            continue
        }

        Write-Host "  Executando testes do módulo: $module" -ForegroundColor Cyan

        $args = @('test', '-B', '-DfailIfNoTests=false')
        if ($Coverage) { $args += '-Djacoco.skip=false' }
        if ($FailFast) { $args += '-Dsurefire.failIfNoSpecifiedTests=false' }

        $exitCode = Invoke-External -File 'mvn' -Arguments $args -WorkingDirectory $modulePath -AllowFailure

        $status = if ($exitCode -eq 0) { 'PASS' } else { 'FAIL' }
        $Global:TestSummary += @{
            Suite = 'Java Unit'
            Module = $module
            Status = $status
            ExitCode = $exitCode
            Timestamp = Get-Date
        }

        if ($exitCode -ne 0) {
            Write-ErrorMsg "Testes Java falharam para $module (código $exitCode)"
            $Global:ExitCode = 1
            if ($FailFast) { break }
        } else {
            Write-Success "Testes Java passaram para $module"
        }
    }
}

function Run-JavaIntegrationTests {
    param([string]$ServiceFilter)
    Write-Section "EXECUTANDO TESTES DE INTEGRAÃ‡ÃƒO JAVA"
    $modules = @('iam-service', 'patient-clinical-service', 'gateway', 'reporting-service', 'backup-service')
    if ($ServiceFilter -ne 'all') { $modules = @($ServiceFilter) }
    foreach ($module in $modules) {
        $modulePath = Join-Path $JavaRoot $module
        if (-not (Test-Path (Join-Path $modulePath 'pom.xml'))) { Write-WarningMsg "MÃ³dulo Java nÃ£o encontrado: $module"; continue }
        $exitCode = Invoke-External -File 'mvn' -Arguments @('verify', '-B', '-DfailIfNoTests=false') -WorkingDirectory $modulePath -AllowFailure
        $status = if ($exitCode -eq 0) { 'PASS' } else { 'FAIL' }
        $Global:TestSummary += @{ Suite = 'Java Integration'; Module = $module; Status = $status; ExitCode = $exitCode; Timestamp = Get-Date }
        if ($exitCode -ne 0) { $Global:ExitCode = 1; if ($FailFast) { break } }
    }
}

function Run-PythonTests {
    Write-Section "EXECUTANDO TESTES PYTHON (PYTEST)"

    $aiServicePath = Join-Path $JavaRoot 'ai-service'
    $aiTestsPath = Join-Path $aiServicePath 'tests'
    $pytestIni = Join-Path $aiServicePath 'pytest.ini'

    if ((Test-Path $aiTestsPath) -and (Test-Path $pytestIni)) {
        Write-Host "  Executando testes do AI Service..." -ForegroundColor Cyan

        $args = @('tests/', '-v', '--tb=short', '-o', 'asyncio_mode=auto', '-m', 'not integration', '--ignore=tests/test_ai_integration_existing_db.py')
        if ($Coverage) { $args += @('--cov=app', '--cov-report=xml:coverage-ai-service.xml', '--cov-report=term-missing') }
        if ($FailFast) { $args += '-x' }

        $env:PYTHONPATH = $JavaRoot
        $env:JWT_SECRET_KEY = 'test-only-secret-key-with-at-least-32-characters'

        $exitCode = Invoke-External -File 'python' -Arguments @('-m', 'pytest') + $args -WorkingDirectory $aiServicePath -AllowFailure

        $status = if ($exitCode -eq 0) { 'PASS' } else { 'FAIL' }
        $Global:TestSummary += @{
            Suite = 'Python AI Service'
            Module = 'ai-service'
            Status = $status
            ExitCode = $exitCode
            Timestamp = Get-Date
        }

        if ($exitCode -ne 0) {
            Write-ErrorMsg "Testes Python do AI Service falharam (código $exitCode)"
            $Global:ExitCode = 1
            if ($FailFast) { return }
        } else {
            Write-Success "Testes Python do AI Service passaram"
        }
    } else {
        Write-WarningMsg "Testes do AI Service não encontrados em $aiTestsPath"
    }

    $centralTestsPath = Join-Path $TestsRoot 'python'
    $backendRoot = Join-Path $RepositoryRoot 'backend'

    if (Test-Path $centralTestsPath) {
        Write-Host "  Executando testes Python centralizados..." -ForegroundColor Cyan

        $args = @('-q', $centralTestsPath, '-m', 'not integration')
        if ($Coverage) { $args += @('--cov=.', '--cov-report=term-missing') }
        if ($FailFast) { $args += '-x' }

        $exitCode = Invoke-External -File 'pytest' -Arguments $args -WorkingDirectory $RepositoryRoot -AllowFailure

        $status = if ($exitCode -eq 0) { 'PASS' } else { 'FAIL' }
        $Global:TestSummary += @{
            Suite = 'Python Centralized'
            Module = 'tests/python'
            Status = $status
            ExitCode = $exitCode
            Timestamp = Get-Date
        }

        if ($exitCode -ne 0) {
            Write-ErrorMsg "Testes Python centralizados falharam (código $exitCode)"
            $Global:ExitCode = 1
            if ($FailFast) { return }
        } else {
            Write-Success "Testes Python centralizados passaram"
        }
    } else {
        Write-WarningMsg "Testes Python centralizados não encontrados em $centralTestsPath"
    }
}

function Run-FrontendTests {
    Write-Section "EXECUTANDO TESTES FRONTEND"
    if (-not (Test-Path (Join-Path $FrontendRoot 'package.json'))) { Write-WarningMsg "Frontend nÃ£o encontrado"; return }
    Push-Location $FrontendRoot
    try {
        Invoke-External -File 'npm.cmd' -Arguments @('ci') -WorkingDirectory $FrontendRoot -AllowFailure | Out-Null
        $testExit = Invoke-External -File 'npm.cmd' -Arguments @('run', 'test') -WorkingDirectory $FrontendRoot -AllowFailure
        $status = if ($testExit -eq 0) { 'PASS' } else { 'FAIL' }
        $Global:TestSummary += @{ Suite = 'Frontend Unit'; Module = 'frontend'; Status = $status; ExitCode = $testExit; Timestamp = Get-Date }
        if ($testExit -ne 0) { $Global:ExitCode = 1 }
    } finally { Pop-Location }
}

function Run-SmokeTests {
    Write-Section "EXECUTANDO SMOKE TESTS OPERACIONAIS"

    $smokeScript = Join-Path (Join-Path $TestsRoot 'smoke') 'run-smoke.ps1'
    if (Test-Path $smokeScript) {
        Write-Host "  Executando smoke tests..." -ForegroundColor Cyan
        $exitCode = Invoke-External -File 'powershell.exe' -Arguments @('-File', $smokeScript) -WorkingDirectory $TestsRoot -AllowFailure

        $status = if ($exitCode -in @(0, 2)) { 'PASS' } else { 'FAIL' }
        $Global:TestSummary += @{
            Suite = 'Smoke Tests'
            Module = 'tests/smoke'
            Status = $status
            ExitCode = $exitCode
            Timestamp = Get-Date
        }

        if ($exitCode -notin @(0, 2)) {
            Write-ErrorMsg "Smoke tests falharam (código $exitCode)"
            $Global:ExitCode = 1
        } else {
            Write-Success "Smoke tests passaram"
        }
    } else {
        Write-WarningMsg "Script de smoke tests não encontrado: $smokeScript"
    }
}

function Setup-Environment {
    Write-Section "CONFIGURANDO AMBIENTE"
    $envFile = Join-Path $JavaRoot '.env'
    $envExample = Join-Path $JavaRoot '.env.example'
    if (-not (Test-Path $envFile) -and (Test-Path $envExample)) {
        Copy-Item -Path $envExample -Destination $envFile
        Write-Success "Arquivo .env criado a partir de .env.example"
    }
    $env:JWT_SECRET_KEY = 'test-only-secret-key-with-at-least-32-characters'
    $env:PYTHONPATH = $JavaRoot
    $env:DEBUG = 'false'
    $env:OTEL_SDK_DISABLED = 'true'
    Write-Success "VariÃ¡veis de ambiente configuradas."
}
function Generate-Report {
    $EndTime = Get-Date
    $Duration = ($EndTime - $Global:StartTime).TotalSeconds
    $reportPath = Join-Path $ResultsPath 'test-summary.json'
    $report = @{ repository = $RepositoryRoot; startTime = $Global:StartTime.ToString('o'); endTime = $EndTime.ToString('o'); durationSeconds = $Duration; overallStatus = if ($Global:ExitCode -eq 0) { 'PASS' } else { 'FAIL' }; totalSuites = $Global:TestSummary.Count; suites = $Global:TestSummary }
    $report | ConvertTo-Json -Depth 10 | Out-File -FilePath $reportPath -Encoding utf8
    $txtReport = Join-Path $ResultsPath 'test-summary.txt'
    $report | Out-String | Out-File -FilePath $txtReport -Encoding utf8
}
try {
    Test-Prerequisites
    Setup-Environment
    if ($Mode -in @('unit', 'all') -and $Language -in @('java', 'all')) { Run-JavaUnitTests -ServiceFilter $Service }
    if ($Mode -in @('unit', 'all') -and $Language -in @('python', 'all')) { Run-PythonTests }
    if ($Mode -in @('unit', 'all') -and $Language -in @('frontend', 'all')) { Run-FrontendTests }
    if ($Mode -in @('integration', 'all') -and $Language -in @('java', 'all')) { Start-Infrastructure; try { Run-JavaIntegrationTests -ServiceFilter $Service } finally { if ($CleanUp) { Stop-Infrastructure } } }
    if ($Mode -in @('smoke', 'e2e', 'all')) { Start-Infrastructure; try { Run-SmokeTests } finally { if ($CleanUp) { Stop-Infrastructure } } }
    Generate-Report
    exit $Global:ExitCode
} catch {
    Write-ErrorMsg "Erro crÃ­tico durante a execuÃ§Ã£o: $($_.Exception.Message)"
    $Global:ExitCode = 1
    Generate-Report
    exit $Global:ExitCode
}