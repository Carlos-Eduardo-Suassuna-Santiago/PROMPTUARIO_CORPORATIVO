$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $path ($path + '.before-setup-restore.bak') -Force

$text = [IO.File]::ReadAllText($path)
$marker = 'function Generate-Report {'
if (-not $text.Contains($marker)) { throw 'Generate-Report não localizado.' }

$nl = [Environment]::NewLine
$setup = @(
    'function Setup-Environment {'
    '    Write-Section "CONFIGURANDO AMBIENTE"'
    '    $envFile = Join-Path $JavaRoot ''.env'''
    '    $envExample = Join-Path $JavaRoot ''.env.example'''
    '    if (-not (Test-Path $envFile) -and (Test-Path $envExample)) {'
    '        Copy-Item -Path $envExample -Destination $envFile'
    '        Write-Success "Arquivo .env criado a partir de .env.example"'
    '    }'
    '    $env:JWT_SECRET_KEY = ''test-only-secret-key-with-at-least-32-characters'''
    '    $env:PYTHONPATH = $JavaRoot'
    '    $env:DEBUG = ''false'''
    '    $env:OTEL_SDK_DISABLED = ''true'''
    '    Write-Success "Variáveis de ambiente configuradas."'
    '}'
    ''
) -join $nl

$text = $text.Replace($marker, $setup + $marker)
[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Setup-Environment restaurada.'
