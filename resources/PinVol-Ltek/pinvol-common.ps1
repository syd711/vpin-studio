# PinVol (Ltek): functions shared by install-pinvol.ps1 and update-pinvol.ps1 (dot-sourced; they need this
# file next to them). Windows PowerShell 5.1 and PowerShell 7. Tests: tools/test-scripts.ps1.

# ---------------------------------------------------------------- closing PinVol

# Close PinVol the normal way, so it saves its levels: PinVol (Ltek) gets a "quit" message on its mailslot;
# mjr's PinVol (which ignores it) is asked to close its window. Force-stopped only if still running after that.
# $OnlyPath: close only the PinVol running from this PinVol.exe. Returns the paths that were running.
function Stop-PinVol([string]$OnlyPath = '') {
    $all = @(Get-Process -Name PinVol -ErrorAction SilentlyContinue)
    $mine = @($all | Where-Object { -not $OnlyPath -or $_.Path -eq $OnlyPath })
    if (-not $mine.Count) { return @() }
    $paths = @($mine | ForEach-Object { $_.Path })
    # VPin Studio's own PinVol (in its resources folder) doesn't know "quit" and hides in the tray: ask VPin
    # Studio to close it, the way Studio does itself (it waits for PinVol to save)
    if (@($mine | Where-Object { $_.Path -match '\\resources\\PinVol\.exe$' }).Count) {
        try { [void](Invoke-RestMethod -Uri 'http://localhost:8089/api/v1/pinvol/kill' -TimeoutSec 20) } catch { }
        foreach ($p in $mine) { [void]$p.WaitForExit(10000) }
        $mine = @($mine | Where-Object { $_.Refresh(); -not $_.HasExited })
        if (-not $mine.Count) { return $paths }
    }
    # only one PinVol can own the mailslot; with others running, "quit" might reach the wrong one
    if ($all.Count -eq $mine.Count) {
        if (-not ('PinVolLtek.Slot' -as [type])) {
            Add-Type -Namespace PinVolLtek -Name Slot -MemberDefinition @'
[DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
public static extern IntPtr CreateFileW(string name, uint access, uint share, IntPtr sec, uint disp, uint flags, IntPtr tmpl);
[DllImport("kernel32.dll", SetLastError = true)]
public static extern bool WriteFile(IntPtr h, byte[] buf, int len, out int written, IntPtr ov);
[DllImport("kernel32.dll")]
public static extern bool CloseHandle(IntPtr h);
'@
        }
        $h = [PinVolLtek.Slot]::CreateFileW('\\.\mailslot\Pinscape.PinVol', 0x40000000, 1, [IntPtr]::Zero, 3, 0x80, [IntPtr]::Zero)
        if ($h -ne [IntPtr](-1)) {
            $b = [Text.Encoding]::Unicode.GetBytes('quit'); $n = 0
            [void][PinVolLtek.Slot]::WriteFile($h, $b, $b.Length, [ref]$n, [IntPtr]::Zero)
            [void][PinVolLtek.Slot]::CloseHandle($h)
        }
        foreach ($p in $mine) { [void]$p.WaitForExit(15000) }
    }
    foreach ($p in $mine) {
        $p.Refresh()
        if (-not $p.HasExited) { [void]$p.CloseMainWindow(); [void]$p.WaitForExit(3000) }
        $p.Refresh()
        if (-not $p.HasExited) { Write-Host "PinVol ($($p.Path)) didn't close: stopping it"; Stop-Process -Id $p.Id -Force }
    }
    return $paths
}

# ---------------------------------------------------------------- VPinballX.ini

# Set "Key = Value" in [Section] of an ini text. Returns @{ Text; Changed }. Keeps the file's line ends, the
# other lines and their order; adds the section at the end if it isn't there.
function Set-IniText([string]$Text, [string]$Section, [string]$Key, [string]$Value) {
    $nl = if ($Text -match "`r`n") { "`r`n" } else { "`n" }
    $lines = New-Object System.Collections.Generic.List[string]
    if ($Text.Length) { foreach ($l in ($Text -split "`r?`n")) { $lines.Add($l) } }
    $endsWithNl = $Text.Length -and ($Text.EndsWith("`n"))
    if ($endsWithNl -and $lines.Count -and $lines[$lines.Count - 1] -eq '') { $lines.RemoveAt($lines.Count - 1) }

    $want = "$Key = $Value"
    $secRe = '^\s*\[' + [regex]::Escape($Section) + '\]\s*$'
    $start = -1
    for ($i = 0; $i -lt $lines.Count; $i++) { if ($lines[$i] -match $secRe) { $start = $i; break } }

    $changed = $false
    if ($start -lt 0) {
        if ($lines.Count -and $lines[$lines.Count - 1].Trim() -ne '') { $lines.Add('') }
        $lines.Add("[$Section]"); $lines.Add($want); $changed = $true
    }
    else {
        $end = $lines.Count
        for ($i = $start + 1; $i -lt $lines.Count; $i++) { if ($lines[$i] -match '^\s*\[') { $end = $i; break } }
        $keyRe = '^\s*' + [regex]::Escape($Key) + '\s*='
        $found = -1
        for ($i = $start + 1; $i -lt $end; $i++) { if ($lines[$i] -match $keyRe) { $found = $i; break } }
        if ($found -ge 0) {
            $cur = ($lines[$found] -replace $keyRe, '').Trim()
            if ($cur -ne $Value) { $lines[$found] = $want; $changed = $true }
        }
        else {
            $at = $end
            while ($at -gt $start + 1 -and $lines[$at - 1].Trim() -eq '') { $at-- }
            $lines.Insert($at, $want); $changed = $true
        }
    }
    $out = [string]::Join($nl, $lines.ToArray())
    if ($endsWithNl -or $start -lt 0) { $out += $nl }
    return @{ Text = $out; Changed = $changed }
}

# Switch PinVolLink on in a VPinballX.ini. Backs the file up first (VPinballX.ini.bak-<time>). Returns a line
# for the log. Not while VPX runs: VPX writes its settings when it exits and would undo the change.
function Enable-PinVolLink([string]$IniPath) {
    if (-not (Test-Path $IniPath)) { return "not found: $IniPath" }
    $bytes = [IO.File]::ReadAllBytes($IniPath)
    $bom = $bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF
    $text = [Text.Encoding]::UTF8.GetString($bytes, $(if ($bom) { 3 } else { 0 }), $bytes.Length - $(if ($bom) { 3 } else { 0 }))
    $r = Set-IniText $text 'Plugin.PinVolLink' 'Enable' '1'
    if (-not $r.Changed) { return "PinVolLink is already on in $IniPath" }
    $backup = $IniPath + '.bak-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
    Copy-Item $IniPath $backup -Force
    [IO.File]::WriteAllText($IniPath, $r.Text, (New-Object Text.UTF8Encoding($bom)))
    return "switched PinVolLink on in $IniPath (backup: $(Split-Path -Leaf $backup))"
}

# ---------------------------------------------------------------- finding VPX 10.9

# The version of a VPX EXE as [version], or $null if it can't be read. A variable so the tests can stand in.
$script:VpxVersionOf = {
    param([string]$Exe)
    try { $v = (Get-Item -LiteralPath $Exe).VersionInfo; if ($v.FileMajorPart -gt 0) { return [version]::new($v.FileMajorPart, $v.FileMinorPart) } } catch { }
    return $null
}

# A VPX 10.9 folder: VPinballX*.exe and a plugins folder next to it, and not a 10.8 install (its EXEs say
# 10.8; 10.8 has a plugins folder too, for B2S and DOF). An EXE whose version can't be read counts as 10.9
# only when the folder has the Unified layout's Settings\10.9.
function Test-VpxFolder([string]$Dir) {
    if (-not $Dir -or -not (Test-Path -LiteralPath $Dir -PathType Container)) { return $false }
    $plug = @(Get-ChildItem -LiteralPath $Dir -Directory -ErrorAction SilentlyContinue | Where-Object { $_.Name -ieq 'plugins' })
    $exe = @(Get-ChildItem -LiteralPath $Dir -File -Filter 'VPinballX*.exe' -ErrorAction SilentlyContinue)
    if (-not ($plug.Count -and $exe.Count)) { return $false }
    $known = @($exe | ForEach-Object { & $script:VpxVersionOf $_.FullName } | Where-Object { $_ })
    if ($known.Count) { return [bool](@($known | Where-Object { $_ -ge [version]'10.9' }).Count) }
    return (Test-Path -LiteralPath (Join-Path (Join-Path $Dir 'Settings') '10.9'))
}

# Every VPinballX.ini that VPX run from this folder may read: the Unified layout's <folder>\Settings\10.9 (VPX
# started with -PrefPath, as Popper and the Migration Wizard's shortcut do) and the default
# %APPDATA%\VPinballX\10.9 (VPX started on its own).
function Get-VpxInis([string]$Dir, [string]$AppData = $env:APPDATA) {
    $list = @()
    foreach ($u in (Join-Path (Join-Path (Join-Path $Dir 'Settings') '10.9') 'VPinballX.ini'), (Join-Path (Join-Path (Join-Path $Dir '10.9') 'Settings') 'VPinballX.ini')) {
        if (Test-Path -LiteralPath $u) { $list += $u }
    }
    if ($AppData) {
        $a = Join-Path (Join-Path (Join-Path $AppData 'VPinballX') '10.9') 'VPinballX.ini'
        if (Test-Path -LiteralPath $a) { $list += $a }
    }
    return $list
}

# Find VPX 10.9 folders, best first: -Given, a running VPX, vpx-folder.txt, then a scan of the drives for
# <folder>\Settings\10.9\VPinballX.ini (and VPinballX*.exe in the usual places). $Roots: the drives to scan
# (default: every fixed drive). $Depth: how deep under each drive the VPX folder may be.
function Find-VpxFolders([string]$Given = '', [string]$SavedFile = '', [string[]]$Roots = $null, [int]$Depth = 3) {
    $found = New-Object System.Collections.Generic.List[string]
    function Add([string]$d) {
        if (-not $d) { return }
        try { $full = (Resolve-Path -LiteralPath $d -ErrorAction Stop).Path.TrimEnd('\', '/') } catch { return }
        foreach ($x in $found) { if ($x -ieq $full) { return } }
        if (Test-VpxFolder $full) { $found.Add($full) }
    }

    Add $Given
    Get-Process -Name 'VPinballX*' -ErrorAction SilentlyContinue | Where-Object { $_.Path } | ForEach-Object { Add (Split-Path -Parent $_.Path) }
    if ($SavedFile -and (Test-Path -LiteralPath $SavedFile)) { Add ((Get-Content -LiteralPath $SavedFile -TotalCount 1).Trim()) }

    if ($null -eq $Roots) {
        $Roots = @([IO.DriveInfo]::GetDrives() | Where-Object { $_.DriveType -eq 'Fixed' -and $_.IsReady } | ForEach-Object { $_.RootDirectory.FullName })
    }
    $skip = @('Windows', '$Recycle.Bin', 'System Volume Information', 'ProgramData', 'Recovery', 'PerfLogs', 'node_modules', '.git')
    $queue = New-Object System.Collections.Generic.Queue[object]
    foreach ($r in $Roots) { if (Test-Path -LiteralPath $r) { $queue.Enqueue(@($r, 0)) } }
    while ($queue.Count) {
        $item = $queue.Dequeue(); $dir = $item[0]; $level = $item[1]
        $subs = @(Get-ChildItem -LiteralPath $dir -Directory -Force -ErrorAction SilentlyContinue)
        foreach ($s in $subs) {
            # the Unified layout: <VPX>\Settings\10.9\VPinballX.ini (also accepted: <VPX>\10.9\Settings\VPinballX.ini)
            if ($s.Name -ieq 'Settings' -and (Test-Path -LiteralPath (Join-Path (Join-Path $s.FullName '10.9') 'VPinballX.ini'))) { Add $dir }
            if ($s.Name -ieq '10.9' -and (Test-Path -LiteralPath (Join-Path (Join-Path $s.FullName 'Settings') 'VPinballX.ini'))) { Add $dir }
        }
        if (@(Get-ChildItem -LiteralPath $dir -File -Filter 'VPinballX*.exe' -ErrorAction SilentlyContinue).Count) { Add $dir }
        if ($level -lt $Depth) {
            foreach ($s in $subs) {
                if ($skip -contains $s.Name) { continue }
                if ($s.Attributes -band [IO.FileAttributes]::ReparsePoint) { continue }
                $queue.Enqueue(@($s.FullName, ($level + 1)))
            }
        }
    }
    return $found.ToArray()
}

# Pick one VPX folder: the only one, or ask
function Select-VpxFolder([string[]]$Folders) {
    if (-not $Folders -or -not $Folders.Count) { return '' }
    if ($Folders.Count -eq 1) { return $Folders[0] }
    Write-Host 'VPX 10.9 is in more than one folder:'
    for ($i = 0; $i -lt $Folders.Count; $i++) { Write-Host "  $($i + 1). $($Folders[$i])" }
    $a = Read-Host "Which one gets the PinVolLink plugin? (number, Enter = 1, 0 = none)"
    if (-not $a) { return $Folders[0] }
    $n = 0
    if ([int]::TryParse($a, [ref]$n) -and $n -ge 1 -and $n -le $Folders.Count) { return $Folders[$n - 1] }
    return ''
}

# Copy the plugin folder into <VPX>\plugins\pinvollink (an existing copy goes to <VPX>\_previous\, not inside
# plugins, where VPX would load it twice). Returns a line for the log.
function Install-PinVolLink([string]$VpxDir, [string]$PluginSource) {
    if (Get-Process -Name 'VPinballX*' -ErrorAction SilentlyContinue) { return 'VPX is running: the PinVolLink plugin was not copied. Close VPX and run the script again.' }
    $plugins = @(Get-ChildItem -LiteralPath $VpxDir -Directory | Where-Object { $_.Name -ieq 'plugins' })[0].FullName
    $dest = Join-Path $plugins 'pinvollink'
    if (Test-Path -LiteralPath $dest) {
        $prev = Join-Path (Join-Path $VpxDir '_previous') ('pinvollink-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
        New-Item -ItemType Directory -Force (Split-Path -Parent $prev) | Out-Null
        Move-Item -LiteralPath $dest $prev
    }
    Copy-Item -LiteralPath $PluginSource $dest -Recurse -Force
    return "copied the PinVolLink plugin into $dest"
}
