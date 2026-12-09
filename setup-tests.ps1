# ==============================================================================
# setup-tests.ps1 - Script de setup para execução de testes do hermees agent
# Projeto: PROMPTUARIO DSD - Promptuario Backend
# Uso: pwsh -ExecutionPolicy Bypass -File setup-tests.ps1
# ==============================================================================

[CmdletBinding()]
param(
    [switch]$InstallPythonDeps,
    [switch]$InstallNodeDeps,
    [switch]$VerifyDocker
)

$ErrorActionPreference = 'Stop'
$RepositoryRoot = (Resolve-Path (Join-Path $PSScriptRoot '.')).Path
$JavaRoot = Join-Path $RepositoryRoot 'backend-java'
$BackendRoot = Join-Path $RepositoryRoot 'backend'
$FrontendRoot = Join-Path $RepositoryRoot 'frontend'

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

function Check-Command {
    param([string]$Name, [string]$Command)
    if (Get-Command $Command -ErrorAction SilentlyContinue) {
        Write-Success "$Name está disponível"
        return $true
    } else {
        Write-WarningMsg "$Name não foi encontrado no PATH"
        return $false
    }
}

Write-Host "`n🔧 HERMEES AGENT - SETUP DE AMBIENTE PARA TESTES`n" -ForegroundColor Magenta

# 1. Verificar pré-requisitos
Write-Section "VERIFICANDO PRÉ-REQUISITOS"

$allOk = $true
$allOk = $(Check-Command 'Docker' 'docker') -and $allOk
$allOk = $(Check-Command 'Docker Compose' 'docker') -and $allOk
$allOk = $(Check-Command 'Java' 'java') -and $allOk
$allOk = $(Check-Command 'Maven' 'mvn') -and $allOk
$allOk = $(Check-Command 'Python' 'python') -and $allOk
$allOk = $(Check-Command 'pytest' 'pytest') -and $allOk
$allOk = $(Check-Command 'Node.js' 'node') -and $allOk
$allOk = $(Check-Command 'npm' 'npm') -and $allOk

if (-not $allOk) {
    Write-ErrorMsg "Nem todos os pré-requisitos estão disponíveis. Instale as ferramentas faltantes."
    Write-Host @"
  Docker: https://docs.docker.com/desktop/install/windows/
  Java 21: https://adoptium.net/
  Maven: https://maven.apache.org/install.html
  Python 3.12+: https://www.python.org/
  Node.js 20+: https://nodejs.org/
"@ -ForegroundColor Yellow
    exit 1
}

# 2. Criar .env se não existir
Write-Section "CONFIGURANDO ARQUIVO .ENV"
$envFile = Join-Path $JavaRoot '.env'
$envExample = Join-Path $JavaRoot '.env.example'
if (-not (Test-Path $envFile) -and (Test-Path $envExample)) {
    Copy-Item -Path $envExample -Destination $envFile
    Write-Success "Arquivo .env criado a partir de .env.example"
} else {
    Write-Success "Arquivo .env já existe"
}

# 3. Instalar dependências Python
if ($InstallPythonDeps) {
    Write-Section "INSTALANDO DEPENDÊNCIAS PYTHON"

    $requirementsTest = Join-Path $BackendRoot 'requirements-test.txt'
    if (Test-Path $requirementsTest) {
        Write-Host "  Instalando pytest, pytest-cov, pytest-asyncio..." -ForegroundColor Gray
        & python -m pip install -r $requirementsTest
        Write-Success "Dependências Python instaladas"
    }

    $aiRequirements = Join-Path $JavaRoot 'ai-service' 'requirements.txt'
    if (Test-Path $aiRequirements) {
        Write-Host "  Instalando dependências do AI Service..." -ForegroundColor Gray
        & python -m pip install -r $aiRequirements
        Write-Success "Dependências do AI Service instaladas"
    }
}

# 4. Instalar dependências Node.js
if ($InstallNodeDeps) {
    Write-Section "INSTALANDO DEPENDÊNCIAS NODE.JS"
    if (Test-Path (Join-Path $FrontendRoot 'package.json')) {
        Push-Location $FrontendRoot
        try {
            Write-Host "  Executando npm ci..." -ForegroundColor Gray
            & npm ci
            Write-Success "Dependências do frontend instaladas"
        } finally {
            Pop-Location
        }
    } else {
        Write-WarningMsg "Frontend não encontrado em $FrontendRoot"
    }
}

# 5. Verificar Docker
if ($VerifyDocker) {
    Write-Section "VERIFICANDO DOCKER"
    try {
        & docker version > $null 2>&1
        Write-Success "Docker daemon está rodando"
    } catch {
        Write-WarningMsg "Docker daemon não está rodando. Inicie o Docker Desktop."
    }

    try {
        & docker compose version > $null 2>&1
        Write-Success "Docker Compose está disponível"
    } catch {
        Write-WarningMsg "Docker Compose não está disponível"
    }
}

# 6. Resumo
Write-Section "SETUP CONCLUÍDO"
Write-Success "Ambiente configurado com sucesso!"
Write-Host @"
Próximos passos:
  1. Execute todos os testes:
     pwsh -File run-all-tests.ps1 -Mode all -Coverage

  2. Execute apenas testes unitários:
     pwsh -File run-all-tests.ps1 -Mode unit

  3. Execute apenas testes Java:
     pwsh -File run-all-tests.ps1 -Mode unit -Language java

  4. Execute apenas testes Python:
     pwsh -File run-all-tests.ps1 -Mode unit -Language python

  5. Execute apenas smoke tests:
     pwsh -File run-all-tests.ps1 -Mode smoke

  6. Execute com limpeza de infraestrutura após os testes:
     pwsh -File run-all-tests.ps1 -Mode all -CleanUp

  7. Usando o perfil rápido (sem coverage, fail-fast):
     pwsh -File run-all-tests.ps1 -Mode unit -FailFast

  8. Usando bash (Linux/Mac):
     bash run-all-tests.sh all all

Relatórios serão gerados em: test-results/
"@ -ForegroundColor Cyan