[CmdletBinding()]
param(
    [string[]]$Modules = @("iam-service", "gateway", "patient-clinical-service", "reporting-service", "backup-service")
)

$ErrorActionPreference = "Stop"
$plugin = "org.pitest:pitest-maven:1.17.2:mutationCoverage"
$root = Split-Path -Parent $PSScriptRoot

foreach ($module in $Modules) {
    $modulePath = Join-Path $root $module
    if (-not (Test-Path (Join-Path $modulePath "pom.xml"))) {
        throw "Modulo Maven inexistente: $module"
    }

    Write-Host "Executando mutacao em $module" -ForegroundColor Cyan
    Push-Location $modulePath
    try {
        mvn -B $plugin `
            "-DtargetClasses=br.edu.ifrn.promptuario.*" `
            "-DfailWhenNoMutations=false" `
            "-DoutputFormats=HTML,XML" `
            "-DtimestampedReports=false"
        if ($LASTEXITCODE -ne 0) { throw "PIT falhou em $module" }
    } finally {
        Pop-Location
    }
}

Write-Host "Relatorios PIT gerados em target/pit-reports/mutations.xml e target/pit-reports/index.html." -ForegroundColor Green
