@echo off
timeout /T 8 /nobreak
cd /d %~dp0
if not exist logs mkdir logs

set retries=0

REM Lock test: the exe can only be renamed once the server has exited.
:waitforfile
if exist VPin-Studio-Server.exe.lock del VPin-Studio-Server.exe.lock >nul 2>&1
ren VPin-Studio-Server.exe VPin-Studio-Server.exe.lock >nul 2>&1
if exist VPin-Studio-Server.exe (
    set /a retries+=1
    if %retries% geq 15 (
        echo %date% %time% ERROR: VPin-Studio-Server.exe is still locked after 15 retries >> logs\vpin-studio-server.log
        pause
        exit /b 1
    )
    timeout /T 2 /nobreak
    goto waitforfile
)
ren VPin-Studio-Server.exe.lock VPin-Studio-Server.exe

timeout /T 5 /nobreak

REM Java runtime swap, only if RuntimeUpdater staged a validated runtime in win32\java.new.
REM win32\java is shared with VPin-Studio.exe and VPin-Studio-App.exe: they are closed, the client is restarted afterwards.
set restartclient=0
set runtimefailed=0
if not exist "win32\java.new\bin\java.exe" goto runtimedone
tasklist /FI "IMAGENAME eq VPin-Studio.exe" 2>nul | find /I "VPin-Studio.exe" >nul && set restartclient=1
taskkill /IM VPin-Studio.exe /F >nul 2>&1
taskkill /IM VPin-Studio-App.exe /F >nul 2>&1
set retries=0
:swapruntime
if exist "win32\java.old" rmdir /s /q "win32\java.old"
ren "win32\java" java.old >nul 2>&1
if exist "win32\java\bin\java.exe" (
    set /a retries+=1
    if %retries% geq 15 (
        echo %date% %time% WARN: win32\java is in use, the runtime update is retried with the next update. >> logs\vpin-studio-server.log
        set runtimefailed=1
        goto runtimedone
    )
    timeout /T 2 /nobreak
    goto swapruntime
)
ren "win32\java.new" java
"win32\java\bin\java.exe" -version >nul 2>&1
if errorlevel 1 (
    echo %date% %time% ERROR: The new runtime does not start, restoring the previous one. >> logs\vpin-studio-server.log
    if exist "win32\java" rmdir /s /q "win32\java"
    ren "win32\java.old" java
    set runtimefailed=1
    goto runtimedone
)
if exist "win32\java\.required" del "win32\java\.required"
echo %date% %time% INFO: Java runtime updated, the previous one is deleted on the next start. >> logs\vpin-studio-server.log
:runtimedone

REM The new jars need the staged runtime (marker written by RuntimeUpdater): keep the installed version.
if "%runtimefailed%"=="1" if exist "win32\java.new\.required" (
    echo %date% %time% ERROR: Update aborted, the release requires the new Java runtime, but it could not be installed. >> logs\vpin-studio-server.log
    del VPin-Studio-Server.zip >nul 2>&1
    goto start
)

REM App update, skipped for a runtime-only update.
if not exist VPin-Studio-Server.zip goto start
set retries=0

:update
resources\7z.exe -aoa x "VPin-Studio-Server.zip"
if errorlevel 1 (
    set /a retries+=1
    if %retries% geq 3 (
        echo %date% %time% ERROR: 7-Zip extraction failed after %retries% attempts - the downloaded archive is corrupt, not locked, so retrying extraction cannot fix it. >> logs\vpin-studio-server.log
        del VPin-Studio-Server.zip >nul 2>&1
        echo.
        echo Update failed: the downloaded update archive is corrupt.
        echo The corrupt file has been deleted - please retry the update from VPin Studio so it can be re-downloaded.
        pause
        exit /b 1
    )
    timeout /T 3 /nobreak
    goto update
)
timeout /T 4 /nobreak
del VPin-Studio-Server.zip

:start
wscript server.vbs
if "%restartclient%"=="1" start "" VPin-Studio.exe
exit
