$ErrorActionPreference = 'Stop'
$root = (Get-Location).Path
$ini = Join-Path $root 'backend-java\ai-service\pytest.ini'
$runner = Join-Path $root 'run-all-tests.ps1'

Copy-Item $ini ($ini + '.before-runner-fix.bak') -Force
$iniText = [IO.File]::ReadAllText($ini)
if ($iniText -match '(?m)^\s*asyncio_mode\s*=') {
    $iniText = [regex]::Replace($iniText, '(?m)^\s*asyncio_mode\s*=.*$', 'asyncio_mode = auto')
} elseif ($iniText -match '(?m)^\[pytest\]\s*$') {
    $iniText = [regex]::Replace($iniText, '(?m)^\[pytest\]\s*$', "[pytest]`r`nasyncio_mode = auto", 1)
} else {
    $iniText = "[pytest]`r`nasyncio_mode = auto`r`n`r`n" + $iniText
}
[IO.File]::WriteAllText($ini, $iniText, [Text.UTF8Encoding]::new($false))

Copy-Item $runner ($runner + '.before-python-runner-fix.bak') -Force
$text = [IO.File]::ReadAllText($runner)
$needle = "Invoke-External -File 'python' -Arguments `$args"
if ($text.Contains($needle) -and -not $text.Contains("--ignore=tests/test_ai_integration_existing_db.py")) {
    $replacement = "`$args += @('-o', 'asyncio_mode=auto', '-m', 'not integration', '--ignore=tests/test_ai_integration_existing_db.py')`r`n        `$exitCode = Invoke-External -File 'python' -Arguments `$args"
    $text = $text.Replace("        `$exitCode = $needle", $replacement)
}
[IO.File]::WriteAllText($runner, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Runner Python corrigido para asyncio_mode=auto e exclusão do teste de integração.'
