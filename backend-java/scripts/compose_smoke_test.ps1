[CmdletBinding()]
param(
    [string]$ComposeFile = (Join-Path $PSScriptRoot "..\docker-compose.yml"),
    [string]$HostName = "localhost"
)

$ErrorActionPreference = "Stop"

$expectedServices = @(
    "db-iam",
    "db-patient-clinical",
    "db-reporting",
    "db-ai",
    "redis",
    "rabbitmq",
    "minio",
    "iam-service",
    "patient-clinical-service",
    "ai-service",
    "reporting-service",
    "gateway",
    "postgres-exporter",
    "mongodb-exporter",
    "prometheus",
    "node-exporter",
    "grafana",
    "jaeger",
    "otel-collector",
    "mailpit",
    "backup-service"
)

$forbiddenLegacyServices = @("clinical-service", "keycloak", "loki", "alertmanager", "celery")
$failures = [System.Collections.Generic.List[string]]::new()

function Add-Failure([string]$message) {
    $script:failures.Add($message)
    Write-Host "FAIL  $message" -ForegroundColor Red
}

function Invoke-Compose([string[]]$arguments) {
    $output = & docker compose -f $ComposeFile @arguments 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw ($output -join [Environment]::NewLine)
    }
    return @($output)
}

function Assert-Http([string]$name, [string]$url, [int[]]$expectedStatusCodes = @(200)) {
    try {
        $response = Invoke-WebRequest -UseBasicParsing -TimeoutSec 10 -Uri $url
        if ($expectedStatusCodes -notcontains [int]$response.StatusCode) {
            Add-Failure "$name retornou HTTP $($response.StatusCode); esperado: $($expectedStatusCodes -join ', ')"
            return
        }
        Write-Host "PASS  $name ($($response.StatusCode))" -ForegroundColor Green
    } catch {
        Add-Failure "$name indisponível: $url — $($_.Exception.Message)"
    }
}

Write-Host "Validando configuração Compose: $ComposeFile"
try {
    Invoke-Compose @("config", "--quiet") | Out-Null
    Write-Host "PASS  docker compose config" -ForegroundColor Green
} catch {
    Add-Failure "docker compose config falhou: $($_.Exception.Message)"
}

try {
    $declaredServices = @(Invoke-Compose @("config", "--services") | ForEach-Object { $_.ToString().Trim() } | Where-Object { $_ })
    foreach ($service in $expectedServices) {
        if ($declaredServices -notcontains $service) {
            Add-Failure "serviço esperado não declarado no Compose: $service"
        }
    }
    foreach ($service in $forbiddenLegacyServices) {
        if ($declaredServices -contains $service) {
            Add-Failure "serviço legado não deve fazer parte da topologia atual: $service"
        }
    }
    if ($failures.Count -eq 0) {
        Write-Host "PASS  serviços declarados e ausência de componentes legados" -ForegroundColor Green
    }
} catch {
    Add-Failure "não foi possível ler os serviços declarados no Compose: $($_.Exception.Message)"
}

try {
    $runningServices = @(Invoke-Compose @("ps", "--services", "--filter", "status=running") | ForEach-Object { $_.ToString().Trim() } | Where-Object { $_ })
    foreach ($service in $expectedServices) {
        if ($runningServices -notcontains $service) {
            Add-Failure "serviço não está em execução: $service"
        }
    }
} catch {
    Add-Failure "não foi possível consultar os containers em execução: $($_.Exception.Message)"
}

$httpChecks = @(
    @{ Name = "Gateway health"; Url = "http://$HostName`:8000/healthz"; Status = @(200) },
    @{ Name = "Gateway health agregado"; Url = "http://$HostName`:8000/healthz/services"; Status = @(200) },
    @{ Name = "IAM health"; Url = "http://$HostName`:8001/healthz"; Status = @(200) },
    @{ Name = "Patient-Clinical health"; Url = "http://$HostName`:8002/healthz"; Status = @(200) },
    @{ Name = "AI health"; Url = "http://$HostName`:8004/healthz"; Status = @(200) },
    @{ Name = "Reporting health"; Url = "http://$HostName`:8005/healthz"; Status = @(200) },
    @{ Name = "Backup health"; Url = "http://$HostName`:8006/healthz"; Status = @(200) },
    @{ Name = "MinIO liveness"; Url = "http://$HostName`:9000/minio/health/live"; Status = @(200) },
    @{ Name = "Prometheus ready"; Url = "http://$HostName`:9090/-/ready"; Status = @(200) },
    @{ Name = "Grafana health"; Url = "http://$HostName`:3001/api/health"; Status = @(200) },
    @{ Name = "Mailpit API"; Url = "http://$HostName`:8025/api/v1/info"; Status = @(200) },
    @{ Name = "Jaeger UI"; Url = "http://$HostName`:16686/"; Status = @(200, 302) }
)

foreach ($check in $httpChecks) {
    Assert-Http $check.Name $check.Url $check.Status
}

if ($failures.Count -gt 0) {
    Write-Host "`nSmoke test FAILED: $($failures.Count) verificação(ões)." -ForegroundColor Red
    $failures | ForEach-Object { Write-Host (" - " + $_) -ForegroundColor Red }
    exit 1
}

Write-Host ""
Write-Host 'Smoke test PASSED: topologia Compose real validada.' -ForegroundColor Green
exit 0
