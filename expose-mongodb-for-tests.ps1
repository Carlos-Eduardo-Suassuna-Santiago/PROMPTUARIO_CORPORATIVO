$ErrorActionPreference = 'Stop'
$root = (Get-Location).Path
$compose = @('docker-compose.yml','docker-compose.yaml','compose.yml','compose.yaml') |
    ForEach-Object { Join-Path $root $_ } |
    Where-Object { Test-Path $_ } |
    Select-Object -First 1

if (-not $compose) { throw 'Arquivo Compose não encontrado em backend-java.' }
$text = [IO.File]::ReadAllText($compose)
if ($text -match '(?m)^\s*-\s*["'']?127\.0\.0\.1:27017:27017') {
    Write-Host 'A porta 27017 já está publicada somente no loopback.'
    exit 0
}

$blockPattern = '(?ms)(^  db-ai:\s*\r?\n)(.*?)(?=^  \S|\z)'
$match = [regex]::Match($text, $blockPattern)
if (-not $match.Success) { throw 'Serviço db-ai não encontrado no Compose.' }

$block = $match.Value
if ($block -match '(?m)^\s*ports:') {
    $block = [regex]::Replace($block, '(?m)^(\s*ports:\s*\r?\n)', '$1      - ''127.0.0.1:27017:27017''`r`n', 1)
} else {
    $block = $block.TrimEnd("`r", "`n") + "`r`n    ports:`r`n      - '127.0.0.1:27017:27017'`r`n"
}

Copy-Item $compose ($compose + '.before-mongodb-port.bak') -Force
$text = $text.Substring(0, $match.Index) + $block + $text.Substring($match.Index + $match.Length)
[IO.File]::WriteAllText($compose, $text, [Text.UTF8Encoding]::new($false))
Write-Host "Porta MongoDB publicada somente em 127.0.0.1:27017 em $compose"
