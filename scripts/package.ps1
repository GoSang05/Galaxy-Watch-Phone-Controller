$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    & .\gradlew.bat :core:test :mobile:assembleDebug :wear:assembleDebug :mobile:lintDebug :wear:lintDebug --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build or checks failed' }
    New-Item -ItemType Directory -Force outputs | Out-Null
    Copy-Item mobile\build\outputs\apk\debug\mobile-debug.apk outputs\airmouse-mobile-debug.apk
    Copy-Item wear\build\outputs\apk\debug\wear-debug.apk outputs\airmouse-wear-debug.apk
    Copy-Item README.md outputs\README.md
    Copy-Item docs\VALIDATION.md outputs\VALIDATION.md
    New-Item -ItemType Directory -Force outputs\docs | Out-Null
    Copy-Item docs\* outputs\docs
    Get-FileHash outputs\airmouse-*-debug.apk -Algorithm SHA256 |
        ForEach-Object { "$($_.Hash.ToLower())  $(Split-Path $_.Path -Leaf)" } |
        Set-Content outputs\SHA256SUMS.txt -Encoding utf8
    & git archive --format=zip --prefix=GalaxyWatchAirMouse/ --output=outputs/GalaxyWatchAirMouse-source.zip HEAD
    if ($LASTEXITCODE -ne 0) { throw 'Commit source files before packaging' }
} finally { Pop-Location }
