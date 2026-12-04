param([string]$Archive)

$ErrorActionPreference = 'Stop'
$version = '1.6.0'
$work = Join-Path $PSScriptRoot 'work'
$patches = @('canvas.patch', 'elements.patch') | ForEach-Object { Join-Path $PSScriptRoot $_ }
$suffix = ($patches | ForEach-Object { (Get-FileHash -LiteralPath $_).Hash.Substring(0, 10) }) -join '-'
$checkout = Join-Path $work $suffix
$source = Join-Path $checkout "Glyphwork-$version"
$ready = Join-Path $checkout '.prepared'
if (-not $Archive) {
    New-Item -ItemType Directory -Force $work | Out-Null
    $Archive = Join-Path $work "Glyphwork-$version.zip"
    if (-not (Test-Path -LiteralPath $Archive)) {
        Invoke-WebRequest -Uri "https://codeload.github.com/flyingfinger1/Glyphwork/zip/refs/tags/v$version" -OutFile $Archive
    }
}

$expected = '102F078020446EF6A12C7B135E63CE3E584209CB2241F83A8B9EB34BD89C965A'
if ((Get-FileHash -LiteralPath $Archive -Algorithm SHA256).Hash -ne $expected) {
    throw 'The source archive does not match the reviewed Glyphwork v1.6.0 archive.'
}

if (-not (Test-Path -LiteralPath $source)) {
    Expand-Archive -LiteralPath $Archive -DestinationPath $checkout
}

if (-not (Test-Path -LiteralPath $ready)) {
    Push-Location -LiteralPath $source
    try {
        foreach ($patch in $patches) {
            git apply --reverse --check $patch 2>$null
            if ($LASTEXITCODE -ne 0) {
                git apply --check $patch
                if ($LASTEXITCODE -ne 0) { throw "The patch does not apply to this checkout: $patch" }
                git apply $patch
                if ($LASTEXITCODE -ne 0) { throw "Could not apply the patch: $patch" }
            }
        }
        New-Item -ItemType File -Path $ready | Out-Null
    } finally {
        Pop-Location
    }
}
Write-Output $source
