$ErrorActionPreference = 'Stop'
$path = (Resolve-Path .\run-all-tests.ps1).Path
Copy-Item -LiteralPath $path -Destination ($path + '.before-extra-braces-fix.bak') -Force

$lines = [System.Collections.Generic.List[string]]::new(
    [System.IO.File]::ReadAllLines($path)
)

foreach ($lineNumber in @(496, 163)) {
    $index = $lineNumber - 1
    if ($index -ge $lines.Count -or $lines[$index].Trim() -ne '}') {
        throw "A linha $lineNumber não contém exatamente uma chave de fechamento."
    }
    $lines.RemoveAt($index)
}

[System.IO.File]::WriteAllLines($path, $lines, [System.Text.UTF8Encoding]::new($false))
Write-Host 'Chaves extras removidas. Backup criado em run-all-tests.ps1.before-extra-braces-fix.bak'
