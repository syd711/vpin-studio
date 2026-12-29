# PinVol (Ltek): install, update or check from GitHub. Download this one file and run it:
#
#   powershell -ExecutionPolicy Bypass -File .\get-pinvol.ps1            # asks: report, or install/update
#   powershell -ExecutionPolicy Bypass -File .\get-pinvol.ps1 -Report    # report only, changes nothing
#   powershell -ExecutionPolicy Bypass -File .\get-pinvol.ps1 -Install   # install or update
#   powershell -ExecutionPolicy Bypass -File .\get-pinvol.ps1 -UseWithStudio   # VPin Studio uses PinVol (Ltek)
#
# Install / update:
# 1. Finds where PinVol is running from (or, if it isn't running, where it is installed) and installs there.
#    If that is VPin Studio's resources folder, it installs into C:\vPinball\PinVol-Ltek instead (VPin
#    Studio puts its own PinVol.exe back into resources every time it starts) and takes your levels along.
# 2. Downloads the newest PinVol-Ltek-<version>.zip from GitHub (release-files branch of Ltek/pinvol) and
#    checks it against GitHub's hash.
# 3. Runs the install-pinvol.ps1 from that ZIP: closes PinVol the normal way (it saves first), keeps the old
#    PinVol.exe in _previous\, copies PinVol (Ltek) in, keeps your .ini files, finds VPX 10.9, copies the
#    PinVolLink plugin into its plugins folder, switches it on in VPinballX.ini (backed up first), and starts
#    PinVol again.
#
# Report: writes pinvol-report-<time>.txt in this script's folder (where run-me.bat is) with every folder and file the install would use
# (which PinVol runs, where it would install, which .ini files, which VPX, which VPinballX.ini) and changes
# nothing. Upload it to Ltek/vpin-transfer to have it checked.
#
#   -Target <folder>   install here, no questions about where
#   -VpxFolder <path>  VPX's folder (the one holding plugins\)
#   -Zip <file>        use this ZIP instead of downloading
param(
    [switch]$Report,
    [switch]$Install,
    [switch]$UseWithStudio,
    [string]$Target = '',
    [string]$VpxFolder = '',
    [string]$Zip = '',
    [string]$StudioResources = 'C:\vPinball\VPin-Studio\resources',
    [string[]]$ScanRoots = $null,      # drives to scan for VPX (default: every fixed drive); for tests
    [string]$ReportFile = ''
)
$ErrorActionPreference = 'Stop'
$Default = 'C:\vPinball\PinVol-Ltek'

function Ask($q, $def = 'y') {
    $a = Read-Host "$q [$(if ($def -eq 'y') { 'Y/n' } else { 'y/N' })]"
    if (-not $a) { $a = $def }
    $a -match '^(y|yes|j|ja)$'
}

# a VPin Studio resources folder: "resources" next to VPin-Studio-Server.exe
function Test-StudioResources([string]$dir) {
    if (-not $dir) { return $false }
    if ((Split-Path -Leaf $dir) -ne 'resources') { return $false }
    $parent = Split-Path -Parent $dir
    return (Test-Path (Join-Path $parent 'VPin-Studio-Server.exe')) -or (Test-Path (Join-Path $parent 'VPin-Studio.exe'))
}

function FileVer([string]$p) { try { (Get-Item -LiteralPath $p).VersionInfo.FileVersion } catch { '?' } }

Write-Host 'PinVol (Ltek)' -ForegroundColor Cyan
if (-not $Report -and -not $Install -and -not $UseWithStudio) {
    Write-Host '  1. Report: list the folders and files an install would use (changes nothing)'
    Write-Host '  2. Install or update PinVol (Ltek)'
    Write-Host '  3. Make VPin Studio use PinVol (Ltek), with its table levels and settings moved over'
    $c = Read-Host 'Choose 1, 2 or 3'
    if ($c -eq '1') { $Report = $true } elseif ($c -eq '2') { $Install = $true } elseif ($c -eq '3') { $UseWithStudio = $true } else { Write-Host 'Nothing done.'; exit 0 }
}
if ($UseWithStudio) {
    # the copy installed with PinVol (Ltek), else the newest from GitHub
    $t = if ($Target) { $Target } else { $Default }
    $s = Join-Path $t 'use-with-vpin-studio.ps1'
    if (-not (Test-Path $s)) {
        $s = Join-Path $env:TEMP 'use-with-vpin-studio.ps1'
        Invoke-WebRequest -UseBasicParsing -Uri 'https://raw.githubusercontent.com/Ltek/pinvol/main/tools/use-with-vpin-studio.ps1' -OutFile $s
    }
    & $s -Target $t
    exit $LASTEXITCODE
}
$interactive = -not $Report

# ---- where: the running PinVol, else an installed one
$plan = New-Object System.Collections.Generic.List[string]     # why the target was chosen, for the report
$running = @(Get-Process -Name PinVol -ErrorAction SilentlyContinue | Where-Object { $_.Path } | ForEach-Object { $_.Path } | Select-Object -Unique)
$installed = @($Default, $StudioResources, 'C:\vPinball\PinVol' | Where-Object { Test-Path (Join-Path $_ 'PinVol.exe') })
$iniFrom = ''
if (-not $Target) {
    $found = $null
    if ($running.Count -gt 1) {
        $plan.Add("PinVol runs from more than one place: $($running -join '; ')")
        if ($interactive) {
            for ($i = 0; $i -lt $running.Count; $i++) { Write-Host "  $($i + 1). $($running[$i])" }
            $found = $running[[int](Read-Host 'Which one? (number)') - 1]
        }
        else { $found = $running[0]; $plan.Add("the report assumes the first one") }
    }
    elseif ($running.Count -eq 1) { $found = $running[0] }

    if ($found) { $dir = Split-Path -Parent $found; $plan.Add("PinVol $(FileVer $found) is running from $dir") }
    elseif ($installed.Count) { $dir = $installed[0]; $plan.Add("PinVol isn't running; found $(Join-Path $dir 'PinVol.exe')") }
    else { $dir = $null; $plan.Add("PinVol isn't running and wasn't found in the usual places") }

    if ($dir -and (Test-StudioResources $dir)) {
        $plan.Add("that is VPin Studio's resources folder (Studio puts its own PinVol.exe back there on every start): install into $Default, levels copied from $dir")
        $iniFrom = $dir
        $Target = $Default
        if ($interactive -and -not (Ask "Install into ${Target}?")) {
            if (Ask "Install into VPin Studio's resources folder anyway? (it is replaced again when VPin Studio starts)" 'n') { $Target = $dir; $iniFrom = '' }
            else { $Target = Read-Host 'Folder to install into' }
        }
    }
    elseif ($dir) {
        $Target = $dir
        if ($interactive -and -not (Ask "Install into ${Target}?")) { $Target = Read-Host 'Folder to install into' }
    }
    else {
        $Target = $Default
        if ($interactive -and -not (Ask "Install into ${Target}?")) { $Target = Read-Host 'Folder to install into' }
        if (Test-Path (Join-Path $StudioResources 'PinVolTables.ini')) { $iniFrom = $StudioResources }
    }
}
else { $plan.Add("-Target given: $Target") }
if (-not $Target) { throw 'no folder given' }

# ---- the release: download (checked against GitHub's hash) or -Zip
$tmp = Join-Path $env:TEMP ('pinvol-get-' + [guid]::NewGuid())
New-Item -ItemType Directory $tmp | Out-Null
try {
    $release = ''
    if (-not $Zip) {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        $prefix = 'https://raw.githubusercontent.com/Ltek/pinvol/release-files/'
        $files = Invoke-RestMethod -Uri 'https://api.github.com/repos/Ltek/pinvol/contents/?ref=release-files' -Headers @{ 'User-Agent' = 'PinVol-Ltek' }
        $best = $null
        foreach ($f in $files) {
            if ($f.name -match '^PinVol-Ltek-(\d+(\.\d+){1,3})\.zip$' -and $f.download_url.StartsWith($prefix, 'OrdinalIgnoreCase')) {
                $v = [version]$Matches[1]
                if (-not $best -or $v -gt $best.v) { $best = @{ v = $v; f = $f } }
            }
        }
        if (-not $best) { throw 'no PinVol (Ltek) release found on GitHub' }
        $Zip = Join-Path $tmp $best.f.name
        Write-Host "Downloading $($best.f.name)"
        Invoke-WebRequest -Uri $best.f.download_url -OutFile $Zip -UseBasicParsing -Headers @{ 'User-Agent' = 'PinVol-Ltek' }
        $bytes = [IO.File]::ReadAllBytes($Zip)
        $sha1 = [Security.Cryptography.SHA1]::Create()
        $head = [Text.Encoding]::ASCII.GetBytes("blob $($bytes.Length)`0")
        [void]$sha1.TransformBlock($head, 0, $head.Length, $null, 0)
        [void]$sha1.TransformFinalBlock($bytes, 0, $bytes.Length)
        $hash = -join ($sha1.Hash | ForEach-Object { $_.ToString('x2') })
        if ($hash -ne $best.f.sha) { throw "the download doesn't match GitHub's hash ($hash, expected $($best.f.sha))" }
        $release = "$($best.f.name) from GitHub, hash checked"
    }
    else { $release = "$Zip (given with -Zip)" }
    $src = Join-Path $tmp 'unzipped'
    Expand-Archive -Path $Zip -DestinationPath $src -Force
    $installer = Join-Path $src 'install-pinvol.ps1'
    if (-not (Test-Path $installer)) { throw 'install-pinvol.ps1 is not in the release' }
    . (Join-Path $src 'pinvol-common.ps1')

    if ($Install) {
        $inst = @{ Target = $Target; Yes = $true; StudioResources = $StudioResources }
        if ($iniFrom) { $inst.IniFrom = $iniFrom }
        if ($VpxFolder) { $inst.VpxFolder = $VpxFolder }
        & $installer @inst
        exit $LASTEXITCODE
    }

    # ---- report: what the install would do, changing nothing
    Write-Host 'Building the report (the drive scan for VPX can take a minute)...'
    $out = New-Object System.Collections.Generic.List[string]
    function Rep([string]$t = '') { $out.Add($t) }
    function FileLine([string]$p) {
        if (Test-Path -LiteralPath $p) { $i = Get-Item -LiteralPath $p; "  $p  ($($i.Length) bytes, $($i.LastWriteTime.ToString('yyyy-MM-dd HH:mm'))$(if ($p -like '*.exe') { ', version ' + (FileVer $p) }))" }
        else { "  $p  (not there)" }
    }
    $newExe = Join-Path (Join-Path $src 'PinVol') 'PinVol.exe'
    Rep "PinVol (Ltek) install report, $(Get-Date -Format 'yyyy-MM-dd HH:mm'), $env:COMPUTERNAME"
    Rep "Release: $release; PinVol.exe version $(FileVer $newExe)"
    Rep "Windows: $([Environment]::OSVersion.VersionString); PowerShell $($PSVersionTable.PSVersion)"
    Rep
    Rep '== PinVol running now'
    if ($running.Count) { foreach ($p in $running) { Rep (FileLine $p) } } else { Rep '  none' }
    Rep '== PinVol.exe found in the usual places'
    foreach ($d in $Default, $StudioResources, 'C:\vPinball\PinVol') { Rep (FileLine (Join-Path $d 'PinVol.exe')) }
    Rep
    Rep '== Where it would install'
    foreach ($l in $plan) { Rep "  $l" }
    Rep "  TARGET: $Target"
    $tExe = Join-Path $Target 'PinVol.exe'
    if (Test-Path $tExe) { Rep "  replaces $tExe (version $(FileVer $tExe)); the old one goes to $(Join-Path $Target ('_previous\' + (FileVer $tExe)))" }
    else { Rep "  new install: $tExe" }
    Rep '  files copied in: PinVol.exe, PinVol.exe.config, LICENSE.txt, the .ps1 scripts, README.md, CHANGELOG.md'
    Rep
    Rep '== Levels and settings (.ini): kept if already in the target, else copied once'
    $iniSrc = if ($iniFrom) { $iniFrom } else {
        $other = @($running | Where-Object { $_ -ne $tExe })
        if ($other.Count) { Split-Path -Parent $other[0] } else { $StudioResources }
    }
    foreach ($n in 'PinVolTables.ini', 'PinVolVol.ini', 'PinVolSettings.ini', 'PinVolExtras.ini') {
        $dst = Join-Path $Target $n; $s = Join-Path $iniSrc $n
        if (Test-Path $dst) { Rep "  $n : KEPT $(FileLine $dst)" }
        elseif ($n -eq 'PinVolExtras.ini') { Rep "  $n : made by PinVol (Ltek) when it first saves" }
        elseif (Test-Path $s) { Rep "  $n : COPIED FROM $(FileLine $s)" }
        else { Rep "  $n : not found in $iniSrc, PinVol starts with defaults" }
    }
    $tables = Join-Path $iniSrc 'PinVolTables.ini'
    if (Test-Path $tables) { Rep "  $(@(Get-Content $tables | Where-Object { $_ -match '\t' }).Count) table levels in $tables" }
    Rep
    Rep '== VPX 10.9 (for the PinVolLink plugin)'
    $saved = Join-Path $Target 'vpx-folder.txt'
    if (Test-Path $saved) { Rep "  saved last time: $((Get-Content $saved -TotalCount 1).Trim())" }
    $vrun = @(Get-Process -Name 'VPinballX*' -ErrorAction SilentlyContinue | Where-Object { $_.Path })
    if ($vrun.Count) { Rep "  VPX RUNNING: $($vrun[0].Path)  (the plugin and VPinballX.ini are skipped while VPX runs)" }
    $vpxList = @(Find-VpxFolders -Given $VpxFolder -SavedFile $saved -Roots $ScanRoots)
    if (-not $vpxList.Count) { Rep '  no VPX 10.9 folder found (VPinballX*.exe next to a plugins folder): the plugin would not be installed' }
    $i = 0
    foreach ($v in $vpxList) {
        $i++
        Rep "  $(if ($i -eq 1) { 'WOULD USE' } else { 'also found' }): $v"
        foreach ($e in @(Get-ChildItem -LiteralPath $v -File -Filter 'VPinballX*.exe')) { Rep "    $($e.Name) version $(FileVer $e.FullName)" }
        $pl = Join-Path (Join-Path $v 'plugins') 'pinvollink'
        if (Test-Path $pl) {
            $cfg = Join-Path $pl 'plugin.cfg'
            $ver = if (Test-Path $cfg) { ((Get-Content $cfg) -match '^version' | Select-Object -First 1) } else { '' }
            Rep "    plugin: $pl is there ($ver): replaced, the old one goes to $(Join-Path $v '_previous')"
        }
        else { Rep "    plugin: $pl would be created" }
        $inis = @(Get-VpxInis $v)
        if (-not $inis.Count) { Rep '    VPinballX.ini: none yet (start VPX 10.9 once)' }
        foreach ($ini in $inis) {
            $t = [IO.File]::ReadAllText($ini)
            $on = (Set-IniText $t 'Plugin.PinVolLink' 'Enable' '1').Changed -eq $false
            Rep "    $(FileLine $ini)"
            Rep "      [Plugin.PinVolLink] Enable = 1: $(if ($on) { 'already on' } else { 'WOULD BE ADDED (the file is backed up first)' })"
        }
    }
    Rep
    Rep '== VPin Studio'
    if (Test-Path $StudioResources) {
        Rep "  resources: $StudioResources"
        Rep (FileLine (Join-Path $StudioResources 'PinVol.exe'))
        if ($Target -ne $StudioResources) { Rep "  after installing: VPin Studio > Preferences > PinVol > installation folder = $Target" }
    }
    else { Rep "  not found at $StudioResources" }

    if (-not $ReportFile) { $ReportFile = Join-Path $PSScriptRoot ("pinvol-report-$(Get-Date -Format 'yyyyMMdd-HHmm').txt") }   # next to run-me.bat / this script
    [IO.File]::WriteAllLines($ReportFile, $out.ToArray())
    $out | ForEach-Object { Write-Host $_ }
    Write-Host ''
    Write-Host "Report saved: $ReportFile  (nothing was changed). Upload it to Ltek/vpin-transfer to have it checked." -ForegroundColor Green
}
finally {
    Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue
}
