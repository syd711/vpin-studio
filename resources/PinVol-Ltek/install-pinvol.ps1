# PinVol (Ltek): install from an unzipped release. get-pinvol.ps1 downloads the release and runs this for
# you; by hand, in the unzipped folder:
#
#   powershell -ExecutionPolicy Bypass -File .\install-pinvol.ps1 [-Target <folder>]
#
#   -Target     where PinVol (Ltek) goes (default C:\vPinball\PinVol-Ltek)
#   -IniFrom    where to take PinVolTables.ini, PinVolVol.ini and PinVolSettings.ini from the first time
#               (default: the folder of a running PinVol, else VPin Studio's resources folder)
#   -VpxFolder  VPX's folder (the one holding plugins\), for the PinVolLink plugin; otherwise PinVol finds it
#   -Restart    start PinVol afterwards without asking
#   -Yes        don't ask (for get-pinvol.ps1)
#
# Every running PinVol is closed first (they would fight over the volume); each saves its levels as it
# closes. The .ini files already in -Target are never replaced; an old PinVol.exe there is kept in
# _previous\<version>\. Log: pinvol-update.log in -Target.
param(
    [string]$Target = 'C:\vPinball\PinVol-Ltek',
    [string]$IniFrom = '',
    [string]$StudioResources = 'C:\vPinball\VPin-Studio\resources',
    [string]$VpxFolder = '',
    [switch]$Restart,
    [switch]$Yes
)
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path

function Ask($q) { if ($Yes) { return $true }; (Read-Host "$q [y/n]") -match '^(y|yes|j|ja)$' }
New-Item -ItemType Directory -Force $Target | Out-Null
$log = Join-Path $Target 'pinvol-update.log'
function Say($t) { Add-Content -Path $log -Value ((Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ' ' + $t); Write-Host $t }

. (Join-Path $here 'pinvol-common.ps1')

$exe = Join-Path $here 'PinVol\PinVol.exe'
if (-not (Test-Path $exe)) { throw "PinVol\PinVol.exe not found next to this script ($here)" }
$newVersion = (Get-Item $exe).VersionInfo.FileVersion
$targetExe = Join-Path $Target 'PinVol.exe'

Say "---- install PinVol (Ltek) $newVersion into $Target"
if (-not (Ask "Install PinVol (Ltek) $newVersion into ${Target}?")) { exit 0 }

# where the levels come from the first time: a running PinVol's folder, else VPin Studio's
$running = @(Get-Process -Name PinVol -ErrorAction SilentlyContinue | ForEach-Object { $_.Path } | Where-Object { $_ })
if (-not $IniFrom) {
    $other = @($running | Where-Object { $_ -ne $targetExe })
    $IniFrom = if ($other.Count) { Split-Path -Parent $other[0] } else { $StudioResources }
}

$closed = @(Stop-PinVol)
foreach ($p in $closed) { Say "closed PinVol ($p)" }

if (Test-Path $targetExe) {
    $old = (Get-Item $targetExe).VersionInfo.FileVersion
    $keep = Join-Path $Target ('_previous\' + $old)
    New-Item -ItemType Directory -Force $keep | Out-Null
    Copy-Item $targetExe $keep -Force
    $oldCfg = Join-Path $Target 'PinVol.exe.config'
    if (Test-Path $oldCfg) { Copy-Item $oldCfg $keep -Force }
    Say "kept the old PinVol.exe ($old) in $keep"
}
Copy-Item $exe $Target -Force
$cfg = Join-Path $here 'PinVol\PinVol.exe.config'
if (Test-Path $cfg) { Copy-Item $cfg $Target -Force }
foreach ($n in 'PinVol\LICENSE.txt', 'pinvol-send-msg.ps1', 'update-pinvol.ps1', 'install-pinvol.ps1', 'get-pinvol.ps1', 'pinvol-common.ps1', 'use-with-vpin-studio.ps1', 'install-plugin.ps1', 'README.md', 'CHANGELOG.md') {
    $f = Join-Path $here $n
    if ((Test-Path $f) -and ((Split-Path -Parent (Resolve-Path $f)) -ne (Resolve-Path $Target).Path)) { Copy-Item $f $Target -Force }
}
Say "installed PinVol.exe $newVersion"
# a copy of the plugin, for the App Config tab's Install PinVolLink button
$pl = Join-Path $here 'pinvollink'
if (Test-Path $pl) { Copy-Item $pl $Target -Recurse -Force }

foreach ($n in 'PinVolTables.ini', 'PinVolVol.ini', 'PinVolSettings.ini') {
    $dst = Join-Path $Target $n
    $src = Join-Path $IniFrom $n
    if (Test-Path $dst) { Say "  $n is already there: kept" }
    elseif (Test-Path $src) { Copy-Item $src $dst; Say "  copied $n from $IniFrom" }
    else { Say "  $n not found in $IniFrom (PinVol starts with defaults)" }
}

# the VPX plugin: find VPX 10.9 (a running VPX, vpx-folder.txt, else a scan of the drives for
# <folder>\Settings\10.9\VPinballX.ini), copy PinVolLink into its plugins folder and switch it on in every
# VPinballX.ini that VPX may read (backed up first)
Say 'looking for VPX 10.9...'
$vpxList = @(Find-VpxFolders -Given $VpxFolder -SavedFile (Join-Path $Target 'vpx-folder.txt'))
if (-not $VpxFolder) { $VpxFolder = if ($Yes -and $vpxList.Count) { $vpxList[0] } else { Select-VpxFolder $vpxList } }
$plugin = Join-Path $here 'pinvollink'
if (-not $VpxFolder) {
    Say "VPX 10.9 not found: copy the pinvollink folder into VPX's plugins folder yourself, or run again with -VpxFolder <VPX folder>."
}
elseif (Test-Path $plugin) {
    Say "VPX 10.9: $VpxFolder$(if ($vpxList.Count -gt 1) { ' (also found: ' + (($vpxList | Where-Object { $_ -ne $VpxFolder }) -join ', ') + ')' })"
    Set-Content -Path (Join-Path $Target 'vpx-folder.txt') -Value $VpxFolder
    Say (Install-PinVolLink $VpxFolder $plugin)
    $inis = @(Get-VpxInis $VpxFolder)
    if (-not $inis.Count) { Say "  no VPinballX.ini yet (start VPX 10.9 once, then run this again to switch the plugin on)" }
    elseif (Get-Process -Name 'VPinballX*' -ErrorAction SilentlyContinue) { Say '  VPX is running: the plugin is not switched on (VPX would undo it when it exits). Close VPX and run this again.' }
    else { foreach ($i in $inis) { Say ('  ' + (Enable-PinVolLink $i)) } }
}

# VPin Studio
$studioRes = (Test-Path $StudioResources) -and ((Resolve-Path $Target).Path -eq (Resolve-Path $StudioResources).Path)
if ($studioRes) {
    Write-Host ''
    Write-Host "Note: this is VPin Studio's resources folder. VPin Studio puts its own PinVol.exe back here every time it starts." -ForegroundColor Yellow
}
elseif (Test-Path $StudioResources) {
    Write-Host ''
    Write-Host 'To make VPin Studio use this PinVol, with its levels moved over: run-me.bat, choice 3' -ForegroundColor Yellow
    Write-Host "(or use-with-vpin-studio.ps1 in $Target), with VPin Studio running." -ForegroundColor Yellow
}

if ($Restart -or $closed.Count -or (Ask 'Start PinVol (Ltek) now?')) {
    Start-Process -FilePath $targetExe -WorkingDirectory $Target
    Say 'started PinVol'
}
Say 'done'
