$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root
$Python = Join-Path $Root ".build-venv\Scripts\python.exe"
if (-not (Test-Path $Python)) {
    py -3 -m venv .build-venv
    if ($LASTEXITCODE -ne 0) { throw "Could not create the Python build environment." }
}
& $Python -m pip install --upgrade pip
if ($LASTEXITCODE -ne 0) { throw "Could not update pip." }
$env:VGAMEPAD_SKIP_VIGEMBUS_INSTALL = "true"
& $Python -m pip install --upgrade -e . pyinstaller
if ($LASTEXITCODE -ne 0) { throw "Could not install build dependencies." }
& $Python build.py
if ($LASTEXITCODE -ne 0) { throw "WAWIctrl Desktop build failed." }
