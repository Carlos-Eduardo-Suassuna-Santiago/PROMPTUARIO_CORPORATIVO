$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item $path ($path + '.before-duplicate-markers-fix.bak') -Force

$text = [IO.File]::ReadAllText($path)
$names = @(
    'Start-Infrastructure',
    'Run-JavaUnitTests',
    'Run-PythonTests',
    'Run-SmokeTests'
)

foreach ($name in $names) {
    $duplicate = "function $name {function $name {"
    $single = "function $name {"
    $text = $text.Replace($duplicate, $single)
}

[IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
Write-Host 'Declarações de função duplicadas removidas.'
