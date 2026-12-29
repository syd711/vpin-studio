@echo off
rem PinVol (Ltek): install, update or report. Double-click this file.
rem It gets the newest get-pinvol.ps1 from GitHub (or uses the one next to it when offline) and runs it.
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -UseBasicParsing -Uri 'https://raw.githubusercontent.com/Ltek/pinvol/main/tools/get-pinvol.ps1' -OutFile 'get-pinvol.ps1.new'; Move-Item -Force 'get-pinvol.ps1.new' 'get-pinvol.ps1' } catch { Write-Host 'GitHub not reachable: using the get-pinvol.ps1 that is here.' }"
if not exist "%~dp0get-pinvol.ps1" (
  echo get-pinvol.ps1 is missing and GitHub could not be reached.
  pause
  exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0get-pinvol.ps1" %*
echo.
pause
