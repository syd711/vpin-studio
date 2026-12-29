# PinVol (Ltek): install or update the PinVolLink VPX plugin and switch it on. PinVol's "Install PinVolLink"
# button (App Config tab) runs this; by hand, in PinVol's folder:
#
#   powershell -ExecutionPolicy Bypass -File .\install-plugin.ps1 [-VpxFolder <VPX 10.9 folder>]
#
# The plugin comes from the pinvollink folder next to this script (put there by the install and updates), or
# else from the newest release on GitHub. VPX 10.9 is found as in the install (-VpxFolder, vpx-folder.txt, a
# running VPX, else a scan of the drives); the plugin goes into <VPX>\plugins\pinvollink (an older copy to
# <VPX>\_previous) and [Plugin.PinVolLink] Enable = 1 is set in each VPinballX.ini VPX 10.9 may read, each
# backed up first. VPX must be closed. Log: pinvol-update.log.
param(
    [string]$Target = '',
    [string]$VpxFolder = '',
    [switch]$Pause
)
$ErrorActionPreference = 'Stop'
if (-not $Target) { $Target = $PSScriptRoot }
$log = Join-Path $Target 'pinvol-update.log'
function Say($t) { Add-Content -Path $log -Value ((Get-Date -Format 'yyyy-MM-dd HH:mm:ss') + ' plugin: ' + $t); Write-Host $t }
$tmp = $null
$code = 0
try {
    . (Join-Path $Target 'pinvol-common.ps1')
    Write-Host 'PinVolLink plugin' -ForegroundColor Cyan
    if (Get-Process -Name 'VPinballX*' -ErrorAction SilentlyContinue) { throw 'VPX is running. Close VPX, then try again (VPX writes its settings when it exits and would undo the change).' }

    $src = Join-Path $Target 'pinvollink'
    if (-not (Test-Path (Join-Path $src 'plugin.cfg'))) {
        Say 'no pinvollink folder here: getting the newest release from GitHub'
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
        $tmp = Join-Path $env:TEMP ('pinvol-plugin-' + [guid]::NewGuid())
        New-Item -ItemType Directory $tmp | Out-Null
        $zip = Join-Path $tmp $best.f.name
        Invoke-WebRequest -Uri $best.f.download_url -OutFile $zip -UseBasicParsing -Headers @{ 'User-Agent' = 'PinVol-Ltek' }
        $bytes = [IO.File]::ReadAllBytes($zip)
        $sha1 = [Security.Cryptography.SHA1]::Create()
        $head = [Text.Encoding]::ASCII.GetBytes("blob $($bytes.Length)`0")
        [void]$sha1.TransformBlock($head, 0, $head.Length, $null, 0)
        [void]$sha1.TransformFinalBlock($bytes, 0, $bytes.Length)
        if ((-join ($sha1.Hash | ForEach-Object { $_.ToString('x2') })) -ne $best.f.sha) { throw "the download doesn't match GitHub's hash" }
        Expand-Archive -Path $zip -DestinationPath (Join-Path $tmp 'u') -Force
        $src = Join-Path (Join-Path $tmp 'u') 'pinvollink'
        Copy-Item $src $Target -Recurse -Force     # keep it for next time
    }

    Say 'looking for VPX 10.9...'
    $list = @(Find-VpxFolders -Given $VpxFolder -SavedFile (Join-Path $Target 'vpx-folder.txt'))
    $vpx = if ($VpxFolder -and $list.Count) { $list[0] } elseif (-not $Pause -and $list.Count) { $list[0] } else { Select-VpxFolder $list }
    if (-not $vpx) { throw 'VPX 10.9 not found. Run again with -VpxFolder <your VPX 10.9 folder>.' }
    Say "VPX 10.9: $vpx"
    Set-Content -Path (Join-Path $Target 'vpx-folder.txt') -Value $vpx
    Say (Install-PinVolLink $vpx $src)
    $inis = @(Get-VpxInis $vpx)
    if (-not $inis.Count) { Say 'no VPinballX.ini yet: start VPX 10.9 once, then press the button again to switch the plugin on' }
    foreach ($i in $inis) { Say ('  ' + (Enable-PinVolLink $i)) }
    Write-Host 'Done.' -ForegroundColor Green
}
catch {
    Say ('FAILED: ' + $_.Exception.Message)
    $code = 1
}
finally {
    if ($tmp) { Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue }
    if ($Pause) { Write-Host ''; Read-Host 'Press Enter to close this window' | Out-Null }
}
exit $code
