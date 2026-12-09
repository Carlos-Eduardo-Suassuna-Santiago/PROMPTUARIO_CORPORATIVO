[CmdletBinding()]
param(
    [string]$ComposeFile,
    [string]$HostName = "localhost"
)

$ErrorActionPreference = "Stop"
if ([string]::IsNullOrWhiteSpace($ComposeFile)) {
    $ComposeFile = Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) "..\docker-compose.yml"
}
$expected = @("db-iam", "db-patient-clinical", "db-reporting", "db-ai", "redis", "rabbitmq", "minio", "iam-service", "patient-clinical-service", "ai-service", "reporting-service", "gateway", "postgres-exporter", "mongodb-exporter", "prometheus", "node-exporter", "grafana", "jaeger", "otel-collector", "mailpit", "backup-service")
$legacy = @("clinical-service", "keycloak", "loki", "alertmanager", "celery")
$failures = [System.Collections.Generic.List[string]]::new()

function Fail([string]$message) {
    $script:failures.Add($message)
    Write-Host ("FAIL  " + $message) -ForegroundColor Red
}

function Compose([string[]]$composeArguments) {
    $result = & docker compose -f $ComposeFile @composeArguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw ($result -join [Environment]::NewLine) }
    return $result
}

function HttpCheck([string]$name, [string]$url, [int[]]$allowed = @(200)) {
    try {
        $response = Invoke-WebRequest -UseBasicParsing -TimeoutSec 10 -Uri $url
        if ($allowed -notcontains [int]$response.StatusCode) { Fail "$name returned HTTP $($response.StatusCode)" }
        else { Write-Host ("PASS  " + $name) -ForegroundColor Green }
    } catch { Fail "$name unavailable: $url" }
}

try { Compose @("config", "--quiet") | Out-Null; Write-Host "PASS  compose config" -ForegroundColor Green }
catch { Fail "compose config failed" }

try {
    $declared = @(Compose @("config", "--services") | ForEach-Object { $_.ToString().Trim() } | Where-Object { $_ })
    foreach ($service in $expected) { if ($declared -notcontains $service) { Fail "missing declared service: $service" } }
    foreach ($service in $legacy) { if ($declared -contains $service) { Fail "forbidden legacy service declared: $service" } }
} catch { Fail "could not inspect Compose services" }

try {
    $running = @(Compose @("ps", "--services", "--filter", "status=running") | ForEach-Object { $_.ToString().Trim() } | Where-Object { $_ })
    foreach ($service in $expected) { if ($running -notcontains $service) { Fail "service is not running: $service" } }
} catch { Fail "could not inspect running Compose services" }

$checks = @(
    @("Gateway health", "http://$HostName`:8000/healthz"),
    @("Gateway aggregate health", "http://$HostName`:8000/healthz/services"),
    @("IAM health", "http://$HostName`:8001/healthz"),
    @("Patient-Clinical health", "http://$HostName`:8002/healthz"),
    @("AI health", "http://$HostName`:8004/healthz"),
    @("Reporting health", "http://$HostName`:8005/healthz"),
    @("Backup health", "http://$HostName`:8006/healthz"),
    @("MinIO liveness", "http://$HostName`:9000/minio/health/live"),
    @("Prometheus ready", "http://$HostName`:9090/-/ready"),
    @("Grafana health", "http://$HostName`:3001/api/health"),
    @("Mailpit API", "http://$HostName`:8025/api/v1/info"),
    @("Jaeger UI", "http://$HostName`:16686/")
)
foreach ($check in $checks) { HttpCheck $check[0] $check[1] }

if ($failures.Count -gt 0) {
    Write-Host ""
    Write-Host ("Smoke test FAILED: " + $failures.Count + " failure(s).") -ForegroundColor Red
    $failures | ForEach-Object { Write-Host (" - " + $_) -ForegroundColor Red }
    exit 1
}

Write-Host ""
Write-Host "Smoke test PASSED: real Compose topology validated." -ForegroundColor Green
exit 0
