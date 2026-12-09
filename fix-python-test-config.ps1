$ErrorActionPreference = 'Stop'

$pytestIni = (Resolve-Path .\backend-java\ai-service\pytest.ini).Path
Copy-Item $pytestIni ($pytestIni + '.bak') -Force
$ini = [IO.File]::ReadAllText($pytestIni)
if ($ini -notmatch '(?m)^\s*asyncio_mode\s*=') {
    if ($ini -match '(?m)^\[pytest\]\s*$') {
        $ini = [regex]::Replace($ini, '(?m)^\[pytest\]\s*$', "[pytest]`r`nasyncio_mode = auto", 1)
    } else {
        $ini = "[pytest]`r`nasyncio_mode = auto`r`n`r`n" + $ini
    }
} else {
    $ini = [regex]::Replace($ini, '(?m)^\s*asyncio_mode\s*=.*$', 'asyncio_mode = auto')
}
[IO.File]::WriteAllText($pytestIni, $ini, [Text.UTF8Encoding]::new($false))

$runner = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $runner ($runner + '.before-python-config-fix.bak') -Force
$text = [IO.File]::ReadAllText($runner)
$text = $text.Replace("'tests/', '-v', '--tb=short', '-o', 'asyncio_mode=auto', '-m', 'not integration'", "'tests/', '-v', '--tb=short', '-o', 'asyncio_mode=auto', '-m', 'not integration', '--ignore=tests/test_ai_integration_existing_db.py'")
$text = $text.Replace("'tests/', '-v', '--tb=short', '-o', 'asyncio_mode=auto'", "'tests/', '-v', '--tb=short', '-o', 'asyncio_mode=auto'")
[IO.File]::WriteAllText($runner, $text, [Text.UTF8Encoding]::new($false))

Write-Host 'Configuração assíncrona corrigida. O teste dependente de localhost:8000 foi separado da suíte unitária.'
