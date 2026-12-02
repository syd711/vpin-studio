@echo off
timeout /T 4 /nobreak
cd /d %~dp0
if not exist logs mkdir logs

set retries=0

REM Lock test: the exe can only be renamed once the client has exited.
:waitforfile
if exist VPin-Studio.exe.lock del VPin-Studio.exe.lock >nul 2>&1
ren VPin-Studio.exe VPin-Studio.exe.lock >nul 2>&1
if exist VPin-Studio.exe (
    set /a retries+=1
    if %retries% geq 15 (
        echo %date% %time% ERROR: VPin-Studio.exe is still locked after 15 retries >> logs\vpin-studio-ui.log
        pause
        exit /b 1
    )
    timeout /T 2 /nobreak
    goto waitforfile
)
ren VPin-Studio.exe.lock VPin-Studio.exe

REM Java runtime swap of a standalone client, only if RuntimeUpdater staged a validated runtime in win32\java.new.
REM On a full installation the runtime is shared with the server and swapped by update-server.bat.
if exist VPin-Studio-Server.exe goto runtimedone
if not exist "win32\java.new\bin\java.exe" goto runtimedone
set retries=0
:swapruntime
if exist "win32\java.old" rmdir /s /q "win32\java.old"
ren "win32\java" java.old >nul 2>&1
if exist "win32\java\bin\java.exe" (
    set /a retries+=1
    if %retries% geq 15 (
        echo %date% %time% WARN: win32\java is in use, the runtime update is retried with the next update. >> logs\vpin-studio-ui.log
        goto runtimedone
    )
    timeout /T 2 /nobreak
    goto swapruntime
)
ren "win32\java.new" java
"win32\java\bin\java.exe" -version >nul 2>&1
if errorlevel 1 (
    echo %date% %time% ERROR: The new runtime does not start, restoring the previous one. >> logs\vpin-studio-ui.log
    if exist "win32\java" rmdir /s /q "win32\java"
    ren "win32\java.old" java
    goto runtimedone
)
echo %date% %time% INFO: Java runtime updated, the previous one is deleted on the next start. >> logs\vpin-studio-ui.log
:runtimedone

REM App update, skipped for a runtime-only update.
if not exist VPin-Studio.zip goto start
set retries=0

:update
resources\7z.exe -aoa x "VPin-Studio.zip"
if errorlevel 1 (
    set /a retries+=1
    if %retries% geq 3 (
        echo %date% %time% ERROR: 7-Zip extraction failed after %retries% attempts - the downloaded archive is corrupt, not locked, so retrying extraction cannot fix it. >> logs\vpin-studio-ui.log
        del VPin-Studio.zip >nul 2>&1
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
del VPin-Studio.zip

:start
VPin-Studio.exe
exit
