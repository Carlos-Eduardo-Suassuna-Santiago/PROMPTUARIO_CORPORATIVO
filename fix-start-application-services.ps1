$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $path ($path + '.before-app-services-fix.bak') -Force

$text = [IO.File]::ReadAllText($path)
$old = "'db-iam', 'db-patient-clinical', 'db-reporting', 'db-ai', 'redis', 'rabbitmq', 'minio'"
$new = "'db-iam', 'db-patient-clinical', 'db-reporting', 'db-ai', 'redis', 'rabbitmq', 'minio', 'iam-service', 'gateway', 'ai-service', 'patient-clinical-service', 'reporting-service', 'backup-service'"
if (-not $text.Contains($old)) { throw 'Lista de serviços da infraestrutura não localizada.' }
$text = $text.Replace($old, $new)
[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Serviços de aplicação adicionados à inicialização da infraestrutura.'
