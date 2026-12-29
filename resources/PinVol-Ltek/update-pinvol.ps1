# PinVol (Ltek): update to the newest version from GitHub.
#
# PinVol's "Update" button runs this for you. By hand, in PinVol's folder:
#
#   powershell -ExecutionPolicy Bypass -File .\update-pinvol.ps1
#
# It looks on GitHub (release-files branch of Ltek/pinvol) for a newer PinVol-Ltek-<version>.zip, checks the
# download against GitHub's hash, closes PinVol, keeps the old PinVol.exe in _previous\<old version>\,
# copies the new one in, updates the PinVolLink plugin in VPX's plugins folder (unless VPX is running), and
# starts PinVol again if it was running. Your .ini files are never touched. Log: pinvol-update.log.
#
#   -Source <folder>   install from an unzipped release instead of downloading (PinVol's button uses this)
#   -Zip <file>        install from a downloaded ZIP
#   -WaitPid <pid>     wait for that PinVol to close first
#   -Restart           start PinVol afterwards
#   -VpxFolder <path>  VPX's folder (the one holding plugins\); otherwise vpx-folder.txt or a running VPX
param(
    [string]$Target = '',
    [string]$Source = '',
    [string]$Zip = '',
    [int]$WaitPid = 0,
    [switch]$Restart,
    [switch]$Tray,              # start PinVol in the tray (the update was begun from the tray)
    [string]$VpxFolder = ''
)
$ErrorActionPreference = 'Stop'
if (-not $Target) { $Target = Split-Path -Parent $MyInvocation.MyCommand.Path }
if ($Source -and -not $PSBoundParameters.ContainsKey('Target')) {
    # run from the unzipped update folder: PinVol's folder is two levels up (<PinVol>\_update\<version>\)
    $Target = Split-Path -Parent (Split-Path -Parent $Source)
}
$log = Join-Path $Target 'pinvol-update.log'
function Say($t) { $line = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ' ' + $t; Add-Content -Path $log -Value $line; Write-Host $t }


$tmp = $null
try {
    Say "---- PinVol update into $Target"
    $exe = Join-Path $Target 'PinVol.exe'
    $current = if (Test-Path $exe) { (Get-Item $exe).VersionInfo.FileVersion } else { '0.0' }
    Say "installed: $current"

    if (-not $Source) {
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
            if (-not $best) { throw 'no release found on GitHub' }
            if ($best.v -le [version]$current) { Say "The newest version is installed ($current)."; exit 0 }
            Say "downloading $($best.f.name)"
            $tmp = Join-Path $env:TEMP ('pinvol-update-' + [guid]::NewGuid())
            New-Item -ItemType Directory $tmp | Out-Null
            $Zip = Join-Path $tmp $best.f.name
            Invoke-WebRequest -Uri $best.f.download_url -OutFile $Zip -UseBasicParsing -Headers @{ 'User-Agent' = 'PinVol-Ltek' }
            $bytes = [IO.File]::ReadAllBytes($Zip)
            $sha1 = [Security.Cryptography.SHA1]::Create()
            $head = [Text.Encoding]::ASCII.GetBytes("blob $($bytes.Length)`0")
            [void]$sha1.TransformBlock($head, 0, $head.Length, $null, 0)
            [void]$sha1.TransformFinalBlock($bytes, 0, $bytes.Length)
            $hash = -join ($sha1.Hash | ForEach-Object { $_.ToString('x2') })
            if ($hash -ne $best.f.sha) { throw "the download doesn't match GitHub's hash ($hash, expected $($best.f.sha))" }
            Say 'download checked'
        }
        if (-not $tmp) { $tmp = Join-Path $env:TEMP ('pinvol-update-' + [guid]::NewGuid()); New-Item -ItemType Directory $tmp | Out-Null }
        $Source = Join-Path $tmp 'unzipped'
        Expand-Archive -Path $Zip -DestinationPath $Source -Force
    }

    $common = @((Join-Path $Source 'pinvol-common.ps1'), (Join-Path $Target 'pinvol-common.ps1'), (Join-Path $PSScriptRoot 'pinvol-common.ps1')) | Where-Object { Test-Path $_ } | Select-Object -First 1
    if (-not $common) { throw 'pinvol-common.ps1 not found' }
    . $common

    $newExe = Join-Path $Source 'PinVol\PinVol.exe'
    if (-not (Test-Path $newExe)) { throw "PinVol\PinVol.exe not found in $Source" }
    $newVersion = (Get-Item $newExe).VersionInfo.FileVersion
    Say "new: $newVersion"

    # PinVol must be closed: it saves its levels when it closes
    if ($WaitPid -gt 0) {
        Say "waiting for PinVol (process $WaitPid) to close"
        $p = Get-Process -Id $WaitPid -ErrorAction SilentlyContinue
        if ($p -and -not $p.WaitForExit(30000)) { Say 'it did not close in 30 s: stopping it'; Stop-Process -Id $WaitPid -Force }
        $Restart = $true
    }
    $closed = @(Stop-PinVol $exe)
    if ($closed.Count) { Say 'closed PinVol'; $Restart = $true }

    # keep the old build
    if (Test-Path $exe) {
        $keep = Join-Path $Target ('_previous\' + $current)
        New-Item -ItemType Directory -Force $keep | Out-Null
        Copy-Item $exe $keep -Force
        $oldCfg = Join-Path $Target 'PinVol.exe.config'
        if (Test-Path $oldCfg) { Copy-Item $oldCfg $keep -Force }
        Say "kept the old PinVol.exe in $keep"
    }

    Copy-Item $newExe $Target -Force
    $newCfg = Join-Path $Source 'PinVol\PinVol.exe.config'
    if (Test-Path $newCfg) { Copy-Item $newCfg $Target -Force }
    foreach ($n in 'PinVol\LICENSE.txt', 'pinvol-send-msg.ps1', 'update-pinvol.ps1', 'install-pinvol.ps1', 'get-pinvol.ps1', 'pinvol-common.ps1', 'use-with-vpin-studio.ps1', 'install-plugin.ps1', 'README.md', 'CHANGELOG.md') {
        $f = Join-Path $Source $n
        if (Test-Path $f) { Copy-Item $f $Target -Force }
    }
    Say "installed PinVol $newVersion"
    # a copy of the plugin, for the App Config tab's Install PinVolLink button
    $pl = Join-Path $Source 'pinvollink'
    if (Test-Path $pl) { Copy-Item $pl $Target -Recurse -Force }

    # the plugin: only where it is installed already (install-pinvol.ps1 puts it in the first time)
    $vpxList = @(Find-VpxFolders -Given $VpxFolder -SavedFile (Join-Path $Target 'vpx-folder.txt') -Roots @())
    $withPlugin = @($vpxList | Where-Object { Test-Path (Join-Path (Join-Path $_ 'plugins') 'pinvollink') })
    $newPlugin = Join-Path $Source 'pinvollink'
    if (-not $withPlugin.Count) { Say 'PinVolLink plugin not found in a VPX folder: plugin not updated (install-pinvol.ps1 installs it)' }
    elseif (Test-Path $newPlugin) {
        foreach ($v in $withPlugin) {
            Say (Install-PinVolLink $v $newPlugin)
            if (-not (Get-Process -Name 'VPinballX*' -ErrorAction SilentlyContinue)) { foreach ($i in @(Get-VpxInis $v)) { Say ('  ' + (Enable-PinVolLink $i)) } }
        }
    }

    if ($Restart) {
        if ($Tray) { Start-Process -FilePath $exe -WorkingDirectory $Target -ArgumentList '/tray' } else { Start-Process -FilePath $exe -WorkingDirectory $Target }
        Say 'started PinVol'
    }
    Say 'done'
}
catch {
    Say ('UPDATE FAILED: ' + $_.Exception.Message)
    if ($Restart -and (Test-Path (Join-Path $Target 'PinVol.exe')) -and -not (Get-Process -Name PinVol -ErrorAction SilentlyContinue)) {
        Start-Process -FilePath (Join-Path $Target 'PinVol.exe') -WorkingDirectory $Target
    }
    exit 1
}
finally {
    if ($tmp -and (Test-Path $tmp)) { Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue }
}
