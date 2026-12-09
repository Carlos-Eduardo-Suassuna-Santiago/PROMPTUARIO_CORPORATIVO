[CmdletBinding()]
param(
    [string]$BackendRoot
)

$ErrorActionPreference = "Stop"
if ([string]::IsNullOrWhiteSpace($BackendRoot)) {
    $BackendRoot = Join-Path (Split-Path -Parent $MyInvocation.MyCommand.Path) ".."
}
$reports = Get-ChildItem -Path $BackendRoot -Filter "TEST-*.xml" -Recurse -File |
    Where-Object { $_.FullName -match "target[\\/]surefire-reports" }

$total = 0
$failures = 0
$errors = 0
$skipped = 0

foreach ($report in $reports) {
    [xml]$xml = Get-Content -Raw $report.FullName
    $suite = $xml.testsuite
    $total += [int]$suite.tests
    $failures += [int]$suite.failures
    $errors += [int]$suite.errors
    $skipped += [int]$suite.skipped
}

$executed = $total - $skipped
$failed = $failures + $errors
$percentage = if ($executed -gt 0) { [math]::Round(($failed / $executed) * 100, 2) } else { 0 }
$summary = [ordered]@{
    generated_at = (Get-Date).ToUniversalTime().ToString("o")
    total_cases = $total
    executed_cases = $executed
    failed_cases = $failed
    skipped_cases = $skipped
    failure_percentage = $percentage
    source_reports = $reports.Count
}

$output = Join-Path $BackendRoot "regression-summary.json"
$summary | ConvertTo-Json | Set-Content -Encoding UTF8 $output
$summary | Format-List
Write-Host "Resumo salvo em $output" -ForegroundColor Green
