$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
python -m venv (Join-Path $projectRoot 'work/desktop-venv')
$receiverPython = Join-Path $projectRoot 'work/desktop-venv/Scripts/python.exe'
& $receiverPython -m pip install -r (Join-Path $PSScriptRoot 'requirements.txt') pyinstaller==6.22.3
if ($LASTEXITCODE -ne 0) { throw 'Dependencies failed' }
& $receiverPython -m PyInstaller --noconfirm --clean --onefile --windowed --name GalaxyWatchTouchpadReceiver --distpath (Join-Path $projectRoot 'outputs') --workpath (Join-Path $projectRoot 'work/pyinstaller') --specpath (Join-Path $projectRoot 'work') (Join-Path $PSScriptRoot 'receiver.py')
if ($LASTEXITCODE -ne 0) { throw 'Receiver build failed' }
