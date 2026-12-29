# PinVol (Ltek): make VPin Studio use PinVol (Ltek), with Studio's PinVol levels and settings moved over.
#
#   powershell -ExecutionPolicy Bypass -File .\use-with-vpin-studio.ps1          # switch Studio to PinVol (Ltek)
#   powershell -ExecutionPolicy Bypass -File .\use-with-vpin-studio.ps1 -Undo    # back to Studio's own PinVol
#
# VPin Studio must be running (its server answers on localhost:8089). The script:
#  1. asks Studio which PinVol it uses now (Preferences > PinVol > installation folder; empty = its resources)
#  2. asks Studio to stop that PinVol (Studio closes it the normal way, so it saves its levels)
#  3. backs up the .ini files already in PinVol (Ltek)'s folder to _previous\ini-<time>\, then copies
#     PinVolTables.ini (every table level), PinVolVol.ini (global, night, default) and PinVolSettings.ini
#     (keys, sound cards, OSD) from Studio's PinVol folder into it. Studio's files stay as they are.
#  4. sets Studio's PinVol installation folder to PinVol (Ltek)'s folder, the same setting its Preferences page
#     changes, and asks Studio to start PinVol: Studio now starts and edits PinVol (Ltek)
#  5. checks that PinVol (Ltek) runs and that Studio reads the same number of table levels
# PinVol (Ltek) must be installed first (get-pinvol.ps1 / run-me.bat). Log: pinvol-update.log in its folder.
param(
    [string]$Target = 'C:\vPinball\PinVol-Ltek',
    [switch]$Undo,
    [switch]$Yes,                 # don't ask (PinVol's button asked already)
    [int]$WaitPid = 0,
    [switch]$Tray,                # PinVol was in the tray: start it there again            # PinVol (Ltek) that is closing: wait for it first
    [string]$Studio = 'http://localhost:8089/api/v1'
)
$ErrorActionPreference = 'Stop'
$key = 'pinVolInstallationFolder'
$names = 'PinVolTables.ini', 'PinVolVol.ini', 'PinVolSettings.ini'

New-Item -ItemType Directory -Force $Target | Out-Null
$log = Join-Path $Target 'pinvol-update.log'
function Say($t) { Add-Content -Path $log -Value ((Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ' studio: ' + $t); Write-Host $t }
function Get-Studio([string]$path) { Invoke-RestMethod -Uri "$Studio/$path" -TimeoutSec 30 }
function Set-StudioFolder([string]$folder) {
    $body = @{ $key = $folder } | ConvertTo-Json -Compress
    $ok = Invoke-RestMethod -Uri "$Studio/preferences" -Method Put -ContentType 'application/json' -Body $body -TimeoutSec 30
    if (-not $ok) { throw "VPin Studio didn't save its PinVol folder setting" }
}
function Wait-PinVolGone([int]$seconds) {
    for ($i = 0; $i -lt $seconds * 2; $i++) {
        if (-not (Get-Process -Name PinVol -ErrorAction SilentlyContinue)) { return $true }
        Start-Sleep -Milliseconds 500
    }
    return $false
}
function Wait-PinVolFrom([string]$exe, [int]$seconds) {
    for ($i = 0; $i -lt $seconds * 2; $i++) {
        if (Get-Process -Name PinVol -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $exe }) { return $true }
        Start-Sleep -Milliseconds 500
    }
    return $false
}
function Start-PV([string]$exe, [string]$dir) { if ($Tray) { Start-Process -FilePath $exe -WorkingDirectory $dir -ArgumentList '/tray' } else { Start-Process -FilePath $exe -WorkingDirectory $dir } }
function Count-Tables([string]$file) {
    if (-not (Test-Path $file)) { return 0 }
    @(Get-Content $file | Where-Object { $_ -match '\t' -and $_ -notmatch '^\s*#' }).Count
}

Write-Host 'PinVol (Ltek) and VPin Studio' -ForegroundColor Cyan
if ($WaitPid -gt 0) {
    $p = Get-Process -Id $WaitPid -ErrorAction SilentlyContinue
    if ($p -and -not $p.WaitForExit(30000)) { Stop-Process -Id $WaitPid -Force }
}
function Pause-End { if ($Yes) { Write-Host ''; Read-Host 'Press Enter to close this window' | Out-Null } }
try { $pref = Get-Studio "preferences/$key" }
catch {
    Write-Host "VPin Studio isn't answering on $Studio. Start VPin Studio, then run this again." -ForegroundColor Red
    if ($WaitPid -gt 0) { Start-PV (Join-Path $Target 'PinVol.exe') $Target }
    Pause-End; exit 1
}

# Studio's resources folder: next to the running VPin-Studio-Server.exe, else the usual place
$server = Get-Process -Name 'VPin-Studio-Server' -ErrorAction SilentlyContinue | Where-Object { $_.Path } | Select-Object -First 1
$resources = if ($server) { Join-Path (Split-Path -Parent $server.Path) 'resources' } else { 'C:\vPinball\VPin-Studio\resources' }
$current = if ($pref.value) { [string]$pref.value } else { $resources }
Say "VPin Studio uses PinVol in: $current$(if (-not $pref.value) { ' (its own, in resources)' })"

if ($Undo) {
    if (-not $pref.value) { Say 'VPin Studio already uses its own PinVol: nothing to do.'; exit 0 }
    Say 'stopping PinVol (Ltek) through VPin Studio'
    [void](Get-Studio 'pinvol/kill')
    [void](Wait-PinVolGone 20)
    Set-StudioFolder ''
    Say "VPin Studio's PinVol folder is back to its default ($resources)"
    $own = Join-Path $resources 'PinVol.exe'
    [void](Get-Studio 'pinvol/restart')
    if (-not (Wait-PinVolFrom $own 15)) { Start-Process -FilePath $own -WorkingDirectory $resources }
    Say "started VPin Studio's own PinVol again"
    Write-Host "Done. PinVol (Ltek)'s folder $Target is left as it is; table levels changed there since the switch are not copied back." -ForegroundColor Green
    Pause-End
    exit 0
}

$targetExe = Join-Path $Target 'PinVol.exe'
if (-not (Test-Path $targetExe)) { Write-Host "PinVol (Ltek) isn't installed in $Target. Run run-me.bat (Install) first." -ForegroundColor Red; exit 1 }
$tv = (Get-Item $targetExe).VersionInfo.FileVersion
if ((Resolve-Path $current).Path -eq (Resolve-Path $Target).Path) {
    Write-Host "VPin Studio already uses $Target (PinVol $tv)." -ForegroundColor Green
    if ($Yes -or (Read-Host 'Copy the levels and settings from VPin Studio''s resources folder into it again? [y/N]') -notmatch '^(y|yes|j|ja)$') {
        if ($WaitPid -gt 0) { Start-PV $targetExe $Target }
        Pause-End; exit 0
    }
    $current = $resources
}

$missing = @($names | Where-Object { -not (Test-Path (Join-Path $current $_)) })
if ($missing.Count -eq $names.Count) { Write-Host "No PinVol .ini files in ${current}: nothing to move." -ForegroundColor Red; exit 1 }
$n = Count-Tables (Join-Path $current 'PinVolTables.ini')
Write-Host ''
Write-Host "From:  $current ($n table levels)"
Write-Host "To:    $Target (PinVol (Ltek) $tv)"
Write-Host 'The .ini files in the "To" folder are backed up first. VPin Studio''s files are not changed.'
if (-not $Yes -and (Read-Host 'Go on? [Y/n]') -match '^(n|no|nein)$') { exit 0 }

# 2. Studio stops its PinVol (it closes it the normal way first, so the levels are saved)
Say 'stopping PinVol through VPin Studio'
[void](Get-Studio 'pinvol/kill')
if (-not (Wait-PinVolGone 20)) {
    Say 'PinVol is still running: closing it'
    Get-Process -Name PinVol -ErrorAction SilentlyContinue | ForEach-Object { [void]$_.CloseMainWindow() }
    if (-not (Wait-PinVolGone 10)) { Get-Process -Name PinVol -ErrorAction SilentlyContinue | Stop-Process -Force }
}

# 3. the files
$backup = Join-Path $Target ('_previous\ini-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
foreach ($f in $names + 'PinVolExtras.ini') {
    $dst = Join-Path $Target $f
    if (Test-Path $dst) { New-Item -ItemType Directory -Force $backup | Out-Null; Copy-Item $dst $backup -Force }
}
if (Test-Path $backup) { Say "backed up the old .ini files to $backup" }
foreach ($f in $names) {
    $src = Join-Path $current $f
    if (Test-Path $src) { Copy-Item $src (Join-Path $Target $f) -Force; Say "copied $f from $current" }
    else { Say "  $f not in ${current}: skipped" }
}
# PinVol (Ltek)'s own file: "measured" marks etc. belong to the old levels, so it starts fresh with the new ones
$extras = Join-Path $Target 'PinVolExtras.ini'
if (Test-Path $extras) {
    $settings = @(Get-Content $extras | ForEach-Object -Begin { $in = $false } -Process {
        if ($_ -match '^\s*\[') { $in = $_ -match '^\s*\[(Settings|Curve)\]' }
        if ($in -or $_ -match '^\s*#') { $_ }
    })
    Set-Content -Path $extras -Value $settings
    Say 'PinVolExtras.ini: kept the settings and the sound card curve, cleared the table marks (they belonged to the old levels)'
}

# 4. Studio uses PinVol (Ltek)
Set-StudioFolder $Target
Say "VPin Studio's PinVol installation folder is now $Target"
[void](Get-Studio 'pinvol/restart')

# 5. check
# (Studio's restart only starts PinVol when it stopped one, so start it here if it didn't)
if (-not (Wait-PinVolFrom $targetExe 15)) { Start-PV $targetExe $Target }
if (Wait-PinVolFrom $targetExe 15) { Say "PinVol (Ltek) $tv is running" } else { Say "PinVol (Ltek) didn't start: start $targetExe and look at its log" }
try {
    $p = Get-Studio 'pinvol/preferences'
    $seen = @($p.tableEntries).Count
    Say "VPin Studio reads $seen table levels from $Target (copied: $n)"
}
catch { Say "couldn't ask VPin Studio for the levels: $($_.Exception.Message)" }

Write-Host ''
Write-Host 'Done. VPin Studio now starts and edits PinVol (Ltek). To go back: run this with -Undo.' -ForegroundColor Green
Write-Host 'In VPin Studio, Preferences > PinVol shows the new installation folder (reopen the page if it was open).'
Pause-End
