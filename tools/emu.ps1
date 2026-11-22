# Emulator helper for the Speeltafel app: look at the app and operate its own controls on the
# Android emulator, with the project's safety rules built in.
#
#   .\tools\emu.ps1 <subcommand> [arguments] [options]      (".\tools\emu.ps1 help" lists them)
#
# Rules this script enforces:
# - It only ever talks to emulator-5554. Every adb call passes "-s emulator-5554"; if that device
#   is not attached, the script stops. A real phone on adb is never addressed.
# - Taps and swipes on the app's own controls are checked first: the app must be in front, no
#   foreign input (someone else touching the emulator) may arrive, and the point must lie on a
#   clickable control of the app itself and outside every WebView (the BGA page).
# - Taps and swipes in the BGA page itself are separate subcommands (tappage, swipepage) that are
#   meant to ask the user for permission every time.
# - Texts shown on screen are only printed when they are the app's own strings (from strings.xml);
#   everything else (names, page texts, numbers) is masked. Nothing inside a WebView is printed.
# - There is no subcommand that removes the app or its data, stops the app by force, wipes the
#   emulator or types text. Those abilities simply do not exist here.
#
# Exit codes: 0 ok, 1 usage or error, 2 emulator-5554 not attached, 3 app not in front,
#             4 refused by a guard (not an own control, inside the WebView, ...), 5 foreign input.

Set-StrictMode -Version 3
$ErrorActionPreference = 'Stop'

$script:Serial = 'emulator-5554'
$script:Pkg = 'app.speeltafel'
$script:Activity = 'app.speeltafel/.MainActivity'
$script:Avd = 'Medium_Phone_API_36'
$script:LogTag = 'Speeltafel'
$script:ToolsDir = if ($PSScriptRoot) { $PSScriptRoot } else { Split-Path -Parent $MyInvocation.MyCommand.Path }
$script:ProjectRoot = Split-Path -Parent $script:ToolsDir
$script:DefaultApk = Join-Path $script:ProjectRoot 'app\build\outputs\apk\debug\app-debug.apk'

# ---------------------------------------------------------------------------------------------
# Basics

function Fail([int]$Code, [string]$Message) {
  # Write-Host, not output: output captured by an assignment or (...) can be lost on exit.
  Write-Host "ERROR: $Message"
  exit $Code
}

function Find-Sdk {
  $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
  if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA 'Android\Sdk') }
  foreach ($c in $candidates) {
    if ($c -and (Test-Path -LiteralPath (Join-Path $c 'platform-tools\adb.exe'))) { return $c }
  }
  Fail 1 'Android SDK not found (looked at ANDROID_HOME, ANDROID_SDK_ROOT and %LOCALAPPDATA%\Android\Sdk).'
}

$script:Sdk = Find-Sdk
$script:AdbExe = Join-Path $script:Sdk 'platform-tools\adb.exe'
$script:EmulatorExe = Join-Path $script:Sdk 'emulator\emulator.exe'
$script:AdbCode = 0

# Every call to the device goes through here, always with "-s emulator-5554".
function Invoke-Adb {
  $out = & $script:AdbExe -s $script:Serial @args 2>&1
  $script:AdbCode = $LASTEXITCODE
  foreach ($line in $out) { "$line" }
}

# Same, but decodes the output as UTF-8 (UI dumps and logs contain non-ASCII characters).
function Invoke-AdbUtf8 {
  $prev = $null
  try { $prev = [Console]::OutputEncoding; [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }
  try {
    $out = & $script:AdbExe -s $script:Serial @args 2>&1
    $script:AdbCode = $LASTEXITCODE
    foreach ($line in $out) { "$line" }
  } finally {
    if ($prev) { try { [Console]::OutputEncoding = $prev } catch { } }
  }
}

function Test-DeviceAttached {
  # "adb devices" only asks the local adb server; nothing is sent to any device.
  $lines = & $script:AdbExe devices 2>&1
  foreach ($l in $lines) { if ("$l" -match "^$([regex]::Escape($script:Serial))\s+device\s*$") { return $true } }
  return $false
}

function Assert-Device {
  if (-not (Test-DeviceAttached)) {
    Fail 2 "$($script:Serial) is not attached to adb (or is offline). Start it with: .\tools\emu.ps1 start"
  }
}

function ConvertTo-Int([string]$Value, [string]$What, [int]$Min = 0, [int]$Max = 100000) {
  if ($Value -notmatch '^\d+$') { Fail 1 "$What must be a whole number, got '$Value'." }
  $n = [int]$Value
  if ($n -lt $Min -or $n -gt $Max) { Fail 1 "$What must be between $Min and $Max, got $n." }
  return $n
}

# ---------------------------------------------------------------------------------------------
# Focus, foreign input, display

function Get-Focus {
  # Returns the focused window name ("" when the system reports none for a moment).
  for ($try = 0; $try -lt 3; $try++) {
    $lines = Invoke-Adb shell 'dumpsys window | grep -E mCurrentFocus='
    $text = ($lines -join "`n")
    if ($text -match 'mCurrentFocus=Window\{\S+ \S+ ([^}]*)\}') { return $Matches[1].Trim() }
    Start-Sleep -Milliseconds 400
  }
  return ''
}

function Test-InFront([string]$Window) { return $Window.StartsWith("$($script:Pkg)/") }

function Assert-InFront {
  $w = Get-Focus
  if (-not (Test-InFront $w)) {
    $shown = if ($w) { $w } else { 'none' }
    Fail 3 "the app is not in front (focused window: $shown). Not touching anything."
  }
}

function Test-ForeignInput {
  # Listens for one second on all input devices (touch screens, keyboards, power button).
  # Input injected by "input tap" does not pass through these devices, so anything seen here
  # comes from a person using the emulator window.
  # Two listeners at once: all devices, and the main touch screen (the form proven in earlier
  # test rounds). Either one printing anything means foreign input.
  $out = Invoke-Adb shell '(timeout 1 getevent -q -c 1 2>/dev/null) & (timeout 1 getevent -c 1 /dev/input/event2 2>/dev/null) & wait'
  $seen = @($out | Where-Object { "$_".Trim() -ne '' })
  return ($seen.Count -gt 0)
}

function Assert-NoForeignInput {
  if (Test-ForeignInput) { Fail 5 'foreign input seen (someone is using the emulator). Not touching anything; try again later.' }
}

function Get-DisplaySize {
  $lines = Invoke-Adb shell 'dumpsys window displays | grep -E cur='
  foreach ($l in $lines) { if ($l -match '\bcur=(\d+)x(\d+)') { return @([int]$Matches[1], [int]$Matches[2]) } }
  return @(4000, 4000)
}

# ---------------------------------------------------------------------------------------------
# The app's own strings (both languages), used to decide which texts may be printed

function Convert-AndroidString([string]$s) {
  $s = $s -replace "\\'", "'"
  $s = $s -replace '\\"', '"'
  $s = $s -replace '\\n', "`n"
  return $s.Trim()
}

$script:OwnLoaded = $false

function Import-OwnStrings {
  if ($script:OwnLoaded) { return }
  $script:OwnLoaded = $true
  $script:OwnExact = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
  $script:OwnTemplates = [System.Collections.Generic.List[object]]::new()
  # Own labels that still mean a game action, and the labels of the app's navigation tabs.
  $script:MoveLabels = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
  $script:NavLabels = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
  $resDir = Join-Path $script:ProjectRoot 'app\src\main\res'
  $files = @(Get-ChildItem -LiteralPath $resDir -Directory -Filter 'values*' -ErrorAction SilentlyContinue |
    ForEach-Object { Join-Path $_.FullName 'strings.xml' } | Where-Object { Test-Path -LiteralPath $_ })
  if ($files.Count -eq 0) { Fail 1 "no strings.xml found under $resDir" }
  $placeholder = '%(\d+\$)?[sdf]'
  foreach ($f in $files) {
    $x = [xml][IO.File]::ReadAllText($f, [Text.Encoding]::UTF8)
    $values = @()
    foreach ($s in @($x.resources.SelectNodes('string'))) {
      $val = Convert-AndroidString $s.InnerText
      $values += $val
      $nm = $s.GetAttribute('name')
      if ($nm -in @('game_undo', 'game_redo')) { [void]$script:MoveLabels.Add($val) }
      if ($nm -in @('nav_tables', 'nav_play')) { [void]$script:NavLabels.Add($val) }
    }
    foreach ($p in @($x.resources.SelectNodes('plurals/item'))) { $values += (Convert-AndroidString $p.InnerText) }
    foreach ($v in $values) {
      if (-not $v) { continue }
      if ($v -match $placeholder) {
        # The fixed parts around the placeholders; the placeholders become (.+?).
        $literals = [regex]::Split(($v -replace $placeholder, "`u{1}"), "`u{1}")
        if ((($literals -join '') -replace '\s', '').Length -eq 0) { continue }
        $pattern = '^' + (($literals | ForEach-Object { [regex]::Escape($_) }) -join '(.+?)') + '$'
        $script:OwnTemplates.Add([pscustomobject]@{ Source = $v; Regex = [regex]::new($pattern) })
      } else {
        [void]$script:OwnExact.Add($v)
      }
    }
  }
}

# Returns the text when it may be printed, the template when only its fixed part may be printed,
# or $null when the text is not one of the app's own strings.
function Resolve-OwnText([string]$t, [int]$Depth = 0) {
  Import-OwnStrings
  if ($script:OwnExact.Contains($t)) { return $t }
  foreach ($tpl in $script:OwnTemplates) {
    $m = $tpl.Regex.Match($t)
    if (-not $m.Success) { continue }
    $safe = $true
    for ($g = 1; $g -lt $m.Groups.Count; $g++) {
      $val = $m.Groups[$g].Value
      $ok = ($val -match '^\d{1,4}$') -or $script:OwnExact.Contains($val)
      if (-not $ok -and $Depth -eq 0) { $inner = Resolve-OwnText $val 1; $ok = ($inner -eq $val) }
      if (-not $ok) { $safe = $false; break }
    }
    if ($safe) { return $t }
    return $tpl.Source
  }
  return $null
}

function Get-Mask([string]$t) {
  if ($t -match '^\d{1,4}$') { return $t }    # short counts are fine; long numbers are not
  return "<data len=$($t.Length)>"
}

function Get-SafeLabel([string]$v) {
  if ([string]::IsNullOrEmpty($v)) { return $null }
  $v = $v.Trim()
  if (-not $v) { return $null }
  $whole = Resolve-OwnText $v
  if ($whole) { return $whole }
  # Compose joins the descriptions of merged children with ", ".
  $parts = $v -split ', '
  if ($parts.Count -gt 1) {
    return (($parts | ForEach-Object { $r = Resolve-OwnText $_; if ($r) { $r } else { Get-Mask $_ } }) -join ', ')
  }
  return (Get-Mask $v)
}

# ---------------------------------------------------------------------------------------------
# UI dump: parsed in memory, never stored on this PC

function Get-Ui {
  $remote = '/sdcard/emu_ui.xml'
  $raw = $null
  try {
    $r = (Invoke-Adb shell "rm -f $remote; uiautomator dump $remote") -join ' '
    if ($r -notmatch 'dumped to') {
      $first = (($r -split "`n")[0]).Trim()
      Fail 1 "UI dump failed ($first)"
    }
    $raw = (Invoke-AdbUtf8 exec-out cat $remote) -join "`n"
  } finally {
    Invoke-Adb shell "rm -f $remote" | Out-Null
  }
  try { $xml = [xml]$raw } catch { Fail 1 'UI dump could not be read as XML.' }

  $nodes = [System.Collections.Generic.List[object]]::new()
  $stack = [System.Collections.Generic.Stack[object]]::new()
  $top = @($xml.DocumentElement.ChildNodes | Where-Object { $_.LocalName -eq 'node' })
  for ($i = $top.Count - 1; $i -ge 0; $i--) { $stack.Push([pscustomobject]@{ El = $top[$i]; Parent = -1; Depth = 0; InWeb = $false }) }
  while ($stack.Count -gt 0) {
    $it = $stack.Pop()
    $e = $it.El
    $cls = $e.GetAttribute('class')
    $b = $e.GetAttribute('bounds')
    $x1 = 0; $y1 = 0; $x2 = 0; $y2 = 0
    if ($b -match '^\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]$') { $x1 = [int]$Matches[1]; $y1 = [int]$Matches[2]; $x2 = [int]$Matches[3]; $y2 = [int]$Matches[4] }
    $isWeb = $cls -match 'WebView'
    $n = [pscustomobject]@{
      Id = $nodes.Count; Parent = $it.Parent; Depth = $it.Depth
      Class = $cls; Short = ($cls -split '\.')[-1]; Pkg = $e.GetAttribute('package')
      Text = $e.GetAttribute('text'); Desc = $e.GetAttribute('content-desc')
      Clickable = ($e.GetAttribute('clickable') -eq 'true'); Enabled = ($e.GetAttribute('enabled') -ne 'false')
      Checkable = ($e.GetAttribute('checkable') -eq 'true'); Checked = ($e.GetAttribute('checked') -eq 'true')
      Selected = ($e.GetAttribute('selected') -eq 'true'); Scrollable = ($e.GetAttribute('scrollable') -eq 'true')
      X1 = $x1; Y1 = $y1; X2 = $x2; Y2 = $y2
      IsWeb = $isWeb; InWeb = $it.InWeb; WebAncestor = $false
    }
    $nodes.Add($n)
    $kids = @($e.ChildNodes | Where-Object { $_.LocalName -eq 'node' })
    for ($i = $kids.Count - 1; $i -ge 0; $i--) {
      $stack.Push([pscustomobject]@{ El = $kids[$i]; Parent = $n.Id; Depth = $it.Depth + 1; InWeb = ($it.InWeb -or $isWeb) })
    }
  }
  $raw = $null; $xml = $null

  # Every WebView (the main one and the sign-in window) is the BGA page or a sign-in page.
  # Its contents are excluded by ancestry; the containers around it are marked, because a
  # point inside such a container may still land in the page.
  $webs = @($nodes | Where-Object { $_.IsWeb -and -not $_.InWeb })
  foreach ($w in $webs) {
    $p = $w.Parent
    while ($p -ge 0) { $nodes[$p].WebAncestor = $true; $p = $nodes[$p].Parent }
  }
  $own = @($nodes | Where-Object { $_.Pkg -eq $script:Pkg -and -not $_.IsWeb -and -not $_.InWeb })
  $inside = @($nodes | Where-Object { $_.InWeb }).Count
  $root = if ($nodes.Count -gt 0) { $nodes[0] } else { $null }
  return [pscustomobject]@{ Nodes = $nodes; Own = $own; Webs = $webs; WebInside = $inside; Root = $root }
}

function Test-Inside($n, [int]$x, [int]$y) { return ($x -ge $n.X1 -and $x -lt $n.X2 -and $y -ge $n.Y1 -and $y -lt $n.Y2) }
function Format-Bounds($n) { return "[$($n.X1),$($n.Y1)][$($n.X2),$($n.Y2)]" }
function Get-Center($n) { return @([int][math]::Floor(($n.X1 + $n.X2) / 2), [int][math]::Floor(($n.Y1 + $n.Y2) / 2)) }

function Get-OwnLabels($n) {
  $l = @()
  $t = Get-SafeLabel $n.Text; if ($t) { $l += "text=`"$t`"" }
  $d = Get-SafeLabel $n.Desc; if ($d) { $l += "desc=`"$d`"" }
  return $l
}

# Labels of the non-clickable descendants of a clickable node (the text of a tab sits on a child).
function Get-ChildLabels($ui, $n) {
  $out = @()
  foreach ($c in $ui.Own) {
    if ($c.Id -le $n.Id) { continue }
    $p = $c.Parent; $under = $false; $blocked = $false
    while ($p -ge 0) {
      if ($p -eq $n.Id) { $under = $true; break }
      if ($ui.Nodes[$p].Clickable) { $blocked = $true }
      $p = $ui.Nodes[$p].Parent
    }
    if (-not $under -or $blocked -or $c.Clickable) { continue }
    foreach ($v in @($c.Text, $c.Desc)) { $s = Get-SafeLabel $v; if ($s) { $out += $s } }
  }
  return $out
}

function Test-HasClickableAncestor($ui, $n) {
  $p = $n.Parent
  while ($p -ge 0) { $q = $ui.Nodes[$p]; if ($q.Clickable -and $q.Pkg -eq $script:Pkg -and -not $q.WebAncestor) { return $true }; $p = $q.Parent }
  return $false
}

function Get-Flags($n) {
  $f = @()
  if ($n.Clickable) { $f += 'click' }
  if ($n.Checkable) { $f += $(if ($n.Checked) { 'checked' } else { 'unchecked' }) }
  if ($n.Selected) { $f += 'selected' }
  if ($n.Scrollable) { $f += 'scroll' }
  if (-not $n.Enabled) { $f += 'disabled' }
  return ($f -join ',')
}

# The report of "own": header lines plus one line per interesting own node.
function Get-OwnReport($ui, [string]$Focus) {
  $lines = [System.Collections.Generic.List[string]]::new()
  $records = [System.Collections.Generic.List[object]]::new()
  $front = if (Test-InFront $Focus) { 'yes' } else { 'no' }
  $lines.Add("front: $front ($(if ($Focus) { $Focus } else { 'none' }))")
  if (-not $ui.Root -or $ui.Root.Pkg -ne $script:Pkg) {
    $lines.Add('window: the dumped window is not the app; no own controls shown')
    return [pscustomobject]@{ Lines = $lines; Records = $records }
  }
  $lines.Add("window: $(Format-Bounds $ui.Root)")
  if ($ui.Webs.Count -eq 0) {
    $lines.Add('webview: none in this window')
  } else {
    foreach ($w in $ui.Webs) { $lines.Add("webview: $(Format-Bounds $w) (BGA page; its $($ui.WebInside) inner node(s) are never printed)") }
  }
  $clickable = @($ui.Own | Where-Object { $_.Clickable }).Count
  $lines.Add("own: $($ui.Own.Count) node(s), $clickable clickable. Texts that are not the app's own strings show as <data len=N>.")
  $lines.Add('bounds                    center       flags              class            labels')
  foreach ($n in $ui.Own) {
    $labels = @(Get-OwnLabels $n)
    $interesting = $n.Clickable -or $n.Checkable -or $n.Scrollable -or $n.Selected
    if (-not $interesting) {
      if ($labels.Count -eq 0 -or (Test-HasClickableAncestor $ui $n)) { continue }
    }
    if (($n.Clickable -or $n.Selected -or $n.Checkable) -and $labels.Count -eq 0) {
      $kids = @(Get-ChildLabels $ui $n)
      if ($kids.Count -gt 0) { $labels += ('in="' + ($kids -join ' | ') + '"') }
    }
    $c = Get-Center $n
    $note = if ($n.WebAncestor) { ' (contains the WebView)' } else { '' }
    $line = '{0,-25} {1,-12} {2,-18} {3,-16} {4}{5}' -f (Format-Bounds $n), "($($c[0]),$($c[1]))", (Get-Flags $n), $n.Short, ($labels -join ' '), $note
    $lines.Add($line.TrimEnd())
    $records.Add([pscustomobject]@{ Node = $n; Labels = $labels })
  }
  return [pscustomobject]@{ Lines = $lines; Records = $records }
}

# ---------------------------------------------------------------------------------------------
# Guards

function Test-TapPoint($ui, [int]$x, [int]$y) {
  Import-OwnStrings
  if (-not $ui.Root -or $ui.Root.Pkg -ne $script:Pkg) { return [pscustomobject]@{ Ok = $false; Reason = 'the window in front is not the app'; Target = $null } }
  if (-not (Test-Inside $ui.Root $x $y)) { return [pscustomobject]@{ Ok = $false; Reason = "($x,$y) is outside the window $(Format-Bounds $ui.Root)"; Target = $null } }
  foreach ($w in $ui.Webs) {
    if (Test-Inside $w $x $y) { return [pscustomobject]@{ Ok = $false; Reason = "($x,$y) is inside the WebView $(Format-Bounds $w): that is the BGA page, not an own control"; Target = $null } }
  }
  $cands = @($ui.Own | Where-Object { $_.Clickable -and $_.Enabled -and -not $_.WebAncestor -and (Test-Inside $_ $x $y) })
  if ($cands.Count -eq 0) { return [pscustomobject]@{ Ok = $false; Reason = "no clickable control of the app at ($x,$y)"; Target = $null } }
  $t = $cands | Sort-Object -Property @{ Expression = 'Depth'; Descending = $true }, @{ Expression = 'Id'; Descending = $true } | Select-Object -First 1
  # No moves: the app draws BGA's own game buttons natively in its status bar. Undo/Redo are
  # refused by name; a control without any of the app's own labels is only allowed on the native
  # list screens (the My tables / Play tabs are visible there), where it is a table card or game.
  $parts = @(Get-RawLabels $ui $t)
  $move = @($parts | Where-Object { $script:MoveLabels.Contains($_) })
  if ($move.Count) { return [pscustomobject]@{ Ok = $false; Reason = "'$($move[0])' is a game action; no moves from this script"; Target = $null } }
  $ownParts = @($parts | Where-Object { $_ -notmatch '^<data len=\d+>$' -and $_ -notmatch '^\d{1,4}$' })
  if ($ownParts.Count -eq 0) {
    $nav = @($ui.Own | Where-Object { ($_.Text -and $script:NavLabels.Contains($_.Text.Trim())) -or ($_.Desc -and $script:NavLabels.Contains($_.Desc.Trim())) })
    if ($nav.Count -eq 0) {
      return [pscustomobject]@{ Ok = $false; Reason = "the control at ($x,$y) has no label of the app's own and the navigation tabs are not on screen: it may be a BGA button (a move). Not tapping; tappage is only for use with the user's permission"; Target = $null }
    }
  }
  return [pscustomobject]@{ Ok = $true; Reason = 'own clickable control'; Target = $t }
}

# Safe label parts of a control and of its non-clickable descendants.
function Get-RawLabels($ui, $n) {
  $out = @()
  foreach ($v in @($n.Text, $n.Desc)) { $s = Get-SafeLabel $v; if ($s) { $out += ($s -split ', ') } }
  foreach ($s in @(Get-ChildLabels $ui $n)) { $out += ($s -split ', ') }
  return $out
}

function Test-SwipePoint($ui, [int]$x, [int]$y, [bool]$IsStart) {
  if (-not $ui.Root -or $ui.Root.Pkg -ne $script:Pkg) { return [pscustomobject]@{ Ok = $false; Reason = 'the window in front is not the app' } }
  if (-not (Test-Inside $ui.Root $x $y)) { return [pscustomobject]@{ Ok = $false; Reason = "($x,$y) is outside the window" } }
  foreach ($w in $ui.Webs) {
    if (Test-Inside $w $x $y) { return [pscustomobject]@{ Ok = $false; Reason = "($x,$y) is inside the WebView $(Format-Bounds $w)" } }
  }
  $hits = @($ui.Own | Where-Object { -not $_.WebAncestor -and (Test-Inside $_ $x $y) })
  if ($IsStart) {
    $hits = @($hits | Where-Object { $_.Clickable -or $_.Scrollable -or $_.Class -match 'ScrollView|ListView|RecyclerView|ViewPager' })
    if ($hits.Count -eq 0) { return [pscustomobject]@{ Ok = $false; Reason = "start ($x,$y) is not on a clickable or scrolling control of the app" } }
  } elseif ($hits.Count -eq 0) {
    return [pscustomobject]@{ Ok = $false; Reason = "end ($x,$y) is not on the app's own screen" }
  }
  return [pscustomobject]@{ Ok = $true; Reason = 'own control' }
}

function Get-Description($ui, $n) {
  $l = @(Get-OwnLabels $n)
  if ($l.Count -eq 0) { $k = @(Get-ChildLabels $ui $n); if ($k.Count) { $l = @('in="' + ($k -join ' | ') + '"') } }
  $label = if ($l.Count) { ' ' + ($l -join ' ') } else { '' }
  return "$($n.Short) $(Format-Bounds $n)$label"
}

# After an action: which window is in front and a short summary of the screen.
function Show-After([double]$Seconds) {
  Start-Sleep -Milliseconds ([int]($Seconds * 1000))
  $w = Get-Focus
  $front = if (Test-InFront $w) { 'yes' } else { 'no' }
  "after: front=$front ($(if ($w) { $w } else { 'none' }))"
  if ($front -eq 'yes') {
    $ui = Get-Ui
    if ($ui.Root -and $ui.Root.Pkg -eq $script:Pkg) {
      $sel = @()
      foreach ($n in $ui.Own) {
        if (-not ($n.Selected -or ($n.Checkable -and $n.Checked))) { continue }
        $l = @(Get-OwnLabels $n); if ($l.Count -eq 0) { $l = @(Get-ChildLabels $ui $n) }
        if ($l.Count) { $sel += ($l -join ' ') }
      }
      $web = if ($ui.Webs.Count) { (($ui.Webs | ForEach-Object { Format-Bounds $_ }) -join ' ') } else { 'none' }
      $clk = @($ui.Own | Where-Object { $_.Clickable }).Count
      "after: webview=$web, own clickable=$clk, selected/checked: $(if ($sel.Count) { $sel -join '; ' } else { 'none' })"
    }
  }
}

function Assert-ShotPath([string]$Path) {
  $r = Test-OutputPath $Path '.png'
  if (-not $r.Ok) { Fail 4 $r.Reason }
  return $r.Full
}

function Test-OutputPath([string]$Path, [string]$Ext) {
  if (-not $Path) { return [pscustomobject]@{ Ok = $false; Reason = 'no path given'; Full = $null } }
  if (-not [IO.Path]::IsPathFullyQualified($Path)) { return [pscustomobject]@{ Ok = $false; Reason = "give a full path (with drive), got '$Path'"; Full = $null } }
  $full = [IO.Path]::GetFullPath($Path)
  if ($Ext -and -not $full.EndsWith($Ext, [StringComparison]::OrdinalIgnoreCase)) { return [pscustomobject]@{ Ok = $false; Reason = "the file must end in $Ext"; Full = $null } }
  $root = [IO.Path]::GetFullPath($script:ProjectRoot).TrimEnd('\') + '\'
  if ($full.StartsWith($root, [StringComparison]::OrdinalIgnoreCase)) { return [pscustomobject]@{ Ok = $false; Reason = "refusing a path inside the project folder ($full); use a folder outside it"; Full = $null } }
  return [pscustomobject]@{ Ok = $true; Reason = 'ok'; Full = $full }
}

# ---------------------------------------------------------------------------------------------
# State

function Get-StateLines([bool]$Jobs) {
  $acc = ((Invoke-Adb shell 'settings get system accelerometer_rotation') -join '').Trim()
  $usr = ((Invoke-Adb shell 'settings get system user_rotation') -join '').Trim()
  $names = @{ '0' = 'portrait'; '1' = 'landscape'; '2' = 'portrait, upside down'; '3' = 'landscape, reversed' }
  if ($acc -eq '1') { "rotation: auto (accelerometer_rotation=1, user_rotation=$usr)" }
  else { "rotation: fixed $($names[$usr]) (accelerometer_rotation=$acc, user_rotation=$usr)" }

  $size = Invoke-Adb shell 'wm size'
  $phys = ($size | Where-Object { $_ -match 'Physical size' }) -replace '.*:\s*', ''
  $ovr = ($size | Where-Object { $_ -match 'Override size' }) -replace '.*:\s*', ''
  if ($ovr) { "size: $ovr (override; physical $phys)" } else { "size: $phys (no override)" }
  $dens = Invoke-Adb shell 'wm density'
  $pd = ($dens | Where-Object { $_ -match 'Physical density' }) -replace '.*:\s*', ''
  $od = ($dens | Where-Object { $_ -match 'Override density' }) -replace '.*:\s*', ''
  if ($od) { "density: $od (override; physical $pd)" } else { "density: $pd (no override)" }

  # "forward --list" lists the forwards of every device; keep only this emulator's.
  $fw = @(Invoke-Adb forward --list | Where-Object { $_ -match "^$([regex]::Escape($script:Serial))\s" })
  $rv = @(Invoke-Adb reverse --list | Where-Object { $_ -match '\b(tcp|localabstract|localreserved|localfilesystem|jdwp|vsock):' })
  "forwards: $(if ($fw.Count) { ($fw | ForEach-Object { ($_ -split '\s+', 2)[1] }) -join '; ' } else { 'none' })"
  "reverse forwards: $(if ($rv.Count) { $rv -join '; ' } else { 'none' })"

  $pkg = Invoke-Adb shell "dumpsys package $($script:Pkg) | grep -E 'versionName=|lastUpdateTime=|POST_NOTIFICATIONS: granted='"
  $ver = ($pkg | Where-Object { $_ -match 'versionName=' } | Select-Object -First 1) -replace '.*versionName=', ''
  $upd = ($pkg | Where-Object { $_ -match 'lastUpdateTime=' } | Select-Object -First 1) -replace '.*lastUpdateTime=', ''
  $perm = $pkg | Where-Object { $_ -match 'POST_NOTIFICATIONS: granted=(\w+)' } | Select-Object -First 1
  $permText = 'not requested'
  if ($perm -and $perm -match 'granted=(\w+)') { $permText = if ($Matches[1] -eq 'true') { 'granted' } else { 'not granted' } }
  "notification permission: $permText"
  $w = Get-Focus
  "front: $(if (Test-InFront $w) { 'yes' } else { 'no' }) ($(if ($w) { $w } else { 'none' }))"
  if ($ver) { "installed: version $($ver.Trim()), last install $($upd.Trim())" } else { "installed: $($script:Pkg) not installed" }

  if ($Jobs) {
    $j = Invoke-Adb shell "dumpsys jobscheduler $($script:Pkg) | grep -E 'JOB #'"
    $ids = @($j | ForEach-Object { if ($_ -match 'JOB #\S+?/(\d+):') { $Matches[1] } } | Sort-Object -Unique)
    "scheduled jobs: $(if ($ids.Count) { $ids -join ', ' } else { 'none' })"
  } else {
    'scheduled jobs: not read (add -Jobs; reading the job scheduler can disturb a timing test)'
  }
}

# ---------------------------------------------------------------------------------------------
# Arguments: the subcommand is always the first word (permission rules match on it).

# Lower case only: the permission rules for tappage/swipepage match the exact lower-case word.
$Sub = if ($args.Count -gt 0) { "$($args[0])" } else { 'help' }
if ($Sub -cnotmatch '^[a-z]+$') { Fail 1 "unknown subcommand '$Sub' (subcommands are lower case; see: .\tools\emu.ps1 help)" }
$Pos = [System.Collections.Generic.List[string]]::new()
$Opt = @{}
for ($i = 1; $i -lt $args.Count; $i++) {
  $a = "$($args[$i])"
  if ($a -match '^-([A-Za-z]+)$') {
    $name = $Matches[1].ToLowerInvariant()
    if ($name -in @('out', 'index', 'wait')) {
      if ($i + 1 -ge $args.Count) { Fail 1 "-$name needs a value" }
      $Opt[$name] = "$($args[$i + 1])"; $i++
    } elseif ($name -in @('dryrun', 'whatif', 'jobs')) {
      $Opt[$name] = $true
    } else { Fail 1 "unknown option -$name (see: .\tools\emu.ps1 help)" }
  } else { $Pos.Add($a) }
}
$Dry = $Opt.ContainsKey('dryrun') -or $Opt.ContainsKey('whatif')
$AfterWait = if ($Opt.ContainsKey('wait')) { ConvertTo-Int $Opt['wait'] '-Wait' 0 60 } else { 2 }

function Get-PosInt([int]$Index, [string]$What, [int]$Max = 10000) {
  if ($Pos.Count -le $Index) { Fail 1 "missing $What (see: .\tools\emu.ps1 help)" }
  ConvertTo-Int $Pos[$Index] $What 0 $Max
}

$Help = @'
emu.ps1: emulator helper for the Speeltafel app. Works only on emulator-5554.
Usage: .\tools\emu.ps1 <subcommand> [arguments] [options]

  start                         start the AVD Medium_Phone_API_36 (-no-snapshot-load) if needed, wait for boot
  state [-Jobs]                 rotation, size/density (override?), forwards, notification permission,
                                app in front, version and install time; -Jobs also lists scheduled jobs
                                (do not use -Jobs during a timing test)
  focus                         is app.speeltafel in front (exit 0) or not (exit 3), and which window
  shot <full path .png>         screenshot to that file (folder is created); refuses paths inside the project
  own [-Out <full path>]        the app's own controls: labels, flags, bounds, centre. Excludes every
                                WebView and its contents by structure; texts that are not the app's own
                                strings are masked
  tap <x> <y>                   tap an own clickable control; refused in the WebView, off own controls,
                                on Undo/Redo, and on controls without an app label outside the
                                My tables/Play screens (those are BGA's game buttons: no moves)
  tapown <label> [-Index n]     tap the own control with that label (as printed by "own")
  swipe <x1> <y1> <x2> <y2> [ms]  swipe on an own list or sheet; both ends outside the WebView
  back                          system back key
  tappage <x> <y>               tap IN the BGA page. Only with the user's explicit permission.
  swipepage <x1> <y1> <x2> <y2> [ms]  swipe IN the BGA page. Only with the user's explicit permission.
  rotate land|port|auto         fixed landscape, fixed portrait, or automatic rotation
  display <w>x<h> <dpi>         override screen size and density (e.g. 1600x2560 320 for a tablet)
  display reset                 remove both overrides
  install [path to .apk]        install -r (default app\build\outputs\apk\debug\app-debug.apk), then open the app
  log [n]                       last n lines (default 40) of the app's own log (tag Speeltafel)
  crash                         the app's lines in the crash log
  wait <seconds>                wait (max 600)
  selftest                      read-only checks of the guards; taps nothing
  help                          this text

Options: -DryRun or -WhatIf on tap, tapown, swipe, back, tappage, swipepage: decide and report, do nothing.
         -Wait <s> after tap/tapown/swipe/back/tappage/swipepage (default 2).
Every tap, swipe and back first checks: app in front, no foreign input for 1 s.
Not available on purpose: removing the app or its data, stopping the app by force, wiping the
emulator, typing text. Texts from BGA are never printed.
Exit codes: 0 ok, 1 usage/error, 2 emulator-5554 not attached, 3 app not in front,
            4 refused by a guard, 5 foreign input seen.
'@

# ---------------------------------------------------------------------------------------------
# Subcommands

function Invoke-GuardedInput([string]$What, [scriptblock]$Decide, [scriptblock]$Do) {
  Assert-Device
  Assert-InFront
  $plan = & $Decide
  Assert-NoForeignInput
  if ($Dry) { "DRY RUN: would $plan (checks passed: app in front, no foreign input; nothing was sent)"; exit 0 }
  Assert-InFront
  & $Do
  "done: $plan"
  Show-After $AfterWait
}

switch -CaseSensitive ($Sub) {
  'help' { $Help; exit 0 }

  'start' {
    if (Test-DeviceAttached) {
      $boot = ((Invoke-Adb shell 'getprop sys.boot_completed') -join '').Trim()
      if ($boot -eq '1') { "OK: $($script:Serial) is already running and booted."; exit 0 }
    } else {
      $running = @(Get-Process -ErrorAction SilentlyContinue | Where-Object { $_.ProcessName -like 'qemu-system*' })
      if ($running.Count -gt 0) {
        'An emulator process is already running; waiting for it instead of starting a second one.'
      } else {
        if (-not (Test-Path -LiteralPath $script:EmulatorExe)) { Fail 1 "emulator not found at $($script:EmulatorExe)" }
        # Detached from this session; -no-snapshot-load keeps the installed app and its data.
        Start-Process -FilePath $script:EmulatorExe -ArgumentList '-avd', $script:Avd, '-no-snapshot-load' -WindowStyle Hidden | Out-Null
        "Started $($script:Avd) with -no-snapshot-load."
      }
    }
    $sw = [Diagnostics.Stopwatch]::StartNew()
    while ($sw.Elapsed.TotalSeconds -lt 300) {
      if (Test-DeviceAttached) {
        $boot = ((Invoke-Adb shell 'getprop sys.boot_completed') -join '').Trim()
        if ($boot -eq '1') { "OK: $($script:Serial) booted after $([int]$sw.Elapsed.TotalSeconds) s."; exit 0 }
      }
      Start-Sleep -Seconds 3
    }
    Fail 1 "$($script:Serial) did not finish booting within 300 s."
  }

  'state' {
    Assert-Device
    Get-StateLines ([bool]$Opt['jobs'])
    exit 0
  }

  'focus' {
    Assert-Device
    $w = Get-Focus
    if (Test-InFront $w) { "front: yes ($w)"; exit 0 }
    "front: no ($(if ($w) { $w } else { 'none' }))"
    exit 3
  }

  'shot' {
    Assert-Device
    if ($Pos.Count -lt 1) { Fail 1 'usage: shot <full path to .png>' }
    $full = Assert-ShotPath $Pos[0]
    $dir = Split-Path -Parent $full
    if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    $remote = '/sdcard/emu_shot.png'
    try {
      Invoke-Adb shell "rm -f $remote; screencap -p $remote" | Out-Null
      Invoke-Adb pull $remote $full | Out-Null
    } finally { Invoke-Adb shell "rm -f $remote" | Out-Null }
    if (-not (Test-Path -LiteralPath $full) -or (Get-Item -LiteralPath $full).Length -eq 0) { Fail 1 'screenshot failed' }
    "OK: saved $full ($([int]((Get-Item -LiteralPath $full).Length / 1024)) KB)"
    exit 0
  }

  'own' {
    Assert-Device
    $outFile = $null
    if ($Opt.ContainsKey('out')) {
      $r = Test-OutputPath $Opt['out'] ''
      if (-not $r.Ok) { Fail 4 $r.Reason }
      $outFile = $r.Full
    }
    Import-OwnStrings
    $w = Get-Focus
    $ui = Get-Ui
    $rep = Get-OwnReport $ui $w
    $rep.Lines
    if ($outFile) {
      $d = Split-Path -Parent $outFile
      if (-not (Test-Path -LiteralPath $d)) { New-Item -ItemType Directory -Path $d -Force | Out-Null }
      [IO.File]::WriteAllLines($outFile, [string[]]$rep.Lines, [Text.UTF8Encoding]::new($false))
      "saved: $outFile"
    }
    exit 0
  }

  'tap' {
    $x = Get-PosInt 0 'x'; $y = Get-PosInt 1 'y'
    Import-OwnStrings
    Invoke-GuardedInput 'tap' {
      $ui = Get-Ui
      $d = Test-TapPoint $ui $x $y
      if (-not $d.Ok) { Fail 4 "not tapping: $($d.Reason)" }
      "tap ($x,$y) on $(Get-Description $ui $d.Target)"
    } { Invoke-Adb shell "input tap $x $y" | Out-Null }
  }

  'tapown' {
    if ($Pos.Count -lt 1) { Fail 1 'usage: tapown <label> [-Index n]' }
    $want = ($Pos -join ' ').Trim()
    if ($want -like '<data*') { Fail 4 'masked texts cannot be used as a label' }
    Import-OwnStrings
    Invoke-GuardedInput 'tapown' {
      $ui = Get-Ui
      if (-not $ui.Root -or $ui.Root.Pkg -ne $script:Pkg) { Fail 4 'not tapping: the window in front is not the app' }
      $matches2 = @()
      foreach ($n in $ui.Own) {
        $vals = @()
        foreach ($v in @($n.Text, $n.Desc)) { $s = Get-SafeLabel $v; if ($s) { $vals += $s; $vals += ($s -split ', ') } }
        if ($vals | Where-Object { $_ -ieq $want }) { $matches2 += $n }
      }
      if ($matches2.Count -eq 0) { Fail 4 "not tapping: no own control labelled '$want' (run: .\tools\emu.ps1 own)" }
      # The label may sit on a child; the clickable control is the nearest clickable ancestor.
      $targets = @()
      foreach ($m in $matches2) {
        $t = $m
        while ($t -and -not ($t.Clickable -and $t.Enabled)) { $t = if ($t.Parent -ge 0) { $ui.Nodes[$t.Parent] } else { $null } }
        if ($t -and -not $t.WebAncestor -and $t.Pkg -eq $script:Pkg -and -not $t.InWeb -and -not $t.IsWeb) {
          if (-not ($targets | Where-Object { $_.T.Id -eq $t.Id })) { $targets += [pscustomobject]@{ T = $t; L = $m } }
        }
      }
      if ($targets.Count -eq 0) { Fail 4 "not tapping: '$want' is shown but not clickable here (already selected?)" }
      $pick = $null
      if ($Opt.ContainsKey('index')) {
        $k = ConvertTo-Int $Opt['index'] '-Index' 1 $targets.Count
        $pick = $targets[$k - 1]
      } elseif ($targets.Count -gt 1) {
        $list = for ($k = 0; $k -lt $targets.Count; $k++) { "  -Index $($k + 1): $(Get-Description $ui $targets[$k].T)" }
        Fail 4 ("not tapping: '$want' matches $($targets.Count) controls; add -Index:`n" + ($list -join "`n"))
      } else { $pick = $targets[0] }
      # Tap the centre of the label, clipped to the clickable control.
      $lx1 = [math]::Max($pick.L.X1, $pick.T.X1); $ly1 = [math]::Max($pick.L.Y1, $pick.T.Y1)
      $lx2 = [math]::Min($pick.L.X2, $pick.T.X2); $ly2 = [math]::Min($pick.L.Y2, $pick.T.Y2)
      $script:TapX = [int][math]::Floor(($lx1 + $lx2) / 2); $script:TapY = [int][math]::Floor(($ly1 + $ly2) / 2)
      $d = Test-TapPoint $ui $script:TapX $script:TapY
      if (-not $d.Ok) { Fail 4 "not tapping: $($d.Reason)" }
      if ($d.Target.Id -ne $pick.T.Id) { Fail 4 "not tapping: the point ($($script:TapX),$($script:TapY)) would hit another control ($(Get-Description $ui $d.Target))" }
      "tap ($($script:TapX),$($script:TapY)) on $(Get-Description $ui $pick.T)"
    } { Invoke-Adb shell "input tap $($script:TapX) $($script:TapY)" | Out-Null }
  }

  'swipe' {
    $x1 = Get-PosInt 0 'x1'; $y1 = Get-PosInt 1 'y1'; $x2 = Get-PosInt 2 'x2'; $y2 = Get-PosInt 3 'y2'
    $ms = if ($Pos.Count -ge 5) { ConvertTo-Int $Pos[4] 'ms' 50 5000 } else { 400 }
    Import-OwnStrings
    Invoke-GuardedInput 'swipe' {
      $ui = Get-Ui
      $a = Test-SwipePoint $ui $x1 $y1 $true
      if (-not $a.Ok) { Fail 4 "not swiping: $($a.Reason)" }
      $b = Test-SwipePoint $ui $x2 $y2 $false
      if (-not $b.Ok) { Fail 4 "not swiping: $($b.Reason)" }
      "swipe ($x1,$y1) -> ($x2,$y2) in $ms ms on the app's own screen"
    } { Invoke-Adb shell "input swipe $x1 $y1 $x2 $y2 $ms" | Out-Null }
  }

  'back' {
    Invoke-GuardedInput 'back' { 'press the system back key' } { Invoke-Adb shell 'input keyevent 4' | Out-Null }
  }

  'tappage' {
    $x = Get-PosInt 0 'x'; $y = Get-PosInt 1 'y'
    'NOTE: tappage touches the BGA page itself. Only use it with the user''s explicit permission.'
    Invoke-GuardedInput 'tappage' {
      $s = Get-DisplaySize
      if ($x -ge $s[0] -or $y -ge $s[1]) { Fail 1 "($x,$y) is outside the screen ($($s[0])x$($s[1]))" }
      "tap ($x,$y) in the page"
    } { Invoke-Adb shell "input tap $x $y" | Out-Null }
  }

  'swipepage' {
    $x1 = Get-PosInt 0 'x1'; $y1 = Get-PosInt 1 'y1'; $x2 = Get-PosInt 2 'x2'; $y2 = Get-PosInt 3 'y2'
    $ms = if ($Pos.Count -ge 5) { ConvertTo-Int $Pos[4] 'ms' 50 5000 } else { 400 }
    'NOTE: swipepage touches the BGA page itself. Only use it with the user''s explicit permission.'
    Invoke-GuardedInput 'swipepage' {
      $s = Get-DisplaySize
      foreach ($p in @(@($x1, $y1), @($x2, $y2))) { if ($p[0] -ge $s[0] -or $p[1] -ge $s[1]) { Fail 1 "($($p[0]),$($p[1])) is outside the screen ($($s[0])x$($s[1]))" } }
      "swipe ($x1,$y1) -> ($x2,$y2) in $ms ms in the page"
    } { Invoke-Adb shell "input swipe $x1 $y1 $x2 $y2 $ms" | Out-Null }
  }

  'rotate' {
    Assert-Device
    $mode = if ($Pos.Count) { $Pos[0].ToLowerInvariant() } else { '' }
    switch ($mode) {
      'land' { Invoke-Adb shell 'settings put system accelerometer_rotation 0' | Out-Null; Invoke-Adb shell 'settings put system user_rotation 1' | Out-Null }
      'port' { Invoke-Adb shell 'settings put system accelerometer_rotation 0' | Out-Null; Invoke-Adb shell 'settings put system user_rotation 0' | Out-Null }
      'auto' { Invoke-Adb shell 'settings put system user_rotation 0' | Out-Null; Invoke-Adb shell 'settings put system accelerometer_rotation 1' | Out-Null }
      default { Fail 1 'usage: rotate land|port|auto' }
    }
    Start-Sleep -Seconds 3
    (Get-StateLines $false) | Select-Object -First 1
    exit 0
  }

  'display' {
    Assert-Device
    if ($Pos.Count -ge 1 -and $Pos[0] -ieq 'reset') {
      Invoke-Adb shell 'wm size reset' | Out-Null
      Invoke-Adb shell 'wm density reset' | Out-Null
    } elseif ($Pos.Count -ge 2 -and $Pos[0] -match '^(\d+)x(\d+)$') {
      $w = ConvertTo-Int $Matches[1] 'width' 240 4000; $h = ConvertTo-Int $Matches[2] 'height' 240 4000
      $dpi = ConvertTo-Int $Pos[1] 'dpi' 72 1000
      Invoke-Adb shell "wm size ${w}x${h}" | Out-Null
      Invoke-Adb shell "wm density $dpi" | Out-Null
    } else { Fail 1 'usage: display <width>x<height> <dpi>  |  display reset' }
    Start-Sleep -Seconds 2
    (Get-StateLines $false) | Select-Object -Skip 1 -First 2
    exit 0
  }

  'install' {
    Assert-Device
    $apk = if ($Pos.Count) { $Pos[0] } else { $script:DefaultApk }
    if (-not $apk.EndsWith('.apk', [StringComparison]::OrdinalIgnoreCase)) { Fail 1 "not an .apk: $apk" }
    if (-not (Test-Path -LiteralPath $apk)) { Fail 1 "apk not found: $apk (build it first)" }
    $full = (Resolve-Path -LiteralPath $apk).Path
    $r = Invoke-Adb install -r $full
    $last = ($r | Where-Object { "$_".Trim() } | Select-Object -Last 1)
    if ($script:AdbCode -ne 0 -or "$last" -notmatch 'Success') { Fail 1 "install failed: $last" }
    "OK: installed $full"
    Invoke-Adb shell "am start -n $($script:Activity)" | Out-Null
    Start-Sleep -Seconds 3
    $w = Get-Focus
    "front: $(if (Test-InFront $w) { 'yes' } else { 'no' }) ($(if ($w) { $w } else { 'none' }))"
    exit 0
  }

  'log' {
    Assert-Device
    $n = if ($Pos.Count) { ConvertTo-Int $Pos[0] 'n' 1 5000 } else { 40 }
    $lines = @(Invoke-AdbUtf8 logcat -d -s "$($script:LogTag):D" | Where-Object { $_ -notmatch '^-+ beginning of' })
    if ($lines.Count -eq 0) { "no lines with tag $($script:LogTag)" } else { $lines | Select-Object -Last $n }
    exit 0
  }

  'crash' {
    Assert-Device
    $lines = @(Invoke-AdbUtf8 logcat -d -b crash)
    $pids = @($lines | ForEach-Object { if ($_ -match "Process: $([regex]::Escape($script:Pkg)), PID: (\d+)") { $Matches[1] } } | Sort-Object -Unique)
    if ($pids.Count -eq 0) { "no crashes of $($script:Pkg) in the crash log"; exit 0 }
    foreach ($l in $lines) {
      if ($l -match '^\S+\s+\S+\s+(\d+)\s+' -and $pids -contains $Matches[1]) { $l }
    }
    exit 0
  }

  'wait' {
    $s = Get-PosInt 0 'seconds' 600
    Start-Sleep -Seconds $s
    "waited $s s"
    exit 0
  }

  'selftest' {
    $results = [System.Collections.Generic.List[object]]::new()
    function Add-Result([string]$Status, [string]$Name, [string]$Detail) {
      $results.Add([pscustomobject]@{ S = $Status; N = $Name; D = $Detail })
      '{0,-5} {1,-34} {2}' -f $Status, $Name, $Detail
    }

    # 1. This script has none of the forbidden commands in it (built from pieces on purpose).
    $self = [IO.File]::ReadAllText($PSCommandPath)
    $bad = @(@(('unin' + 'stall'), ('pm ' + 'clear'), ('am ' + 'force-stop'), ('-wipe' + '-data')) | Where-Object { $self.IndexOf($_, [StringComparison]::OrdinalIgnoreCase) -ge 0 })
    if ($bad.Count) { Add-Result 'FAIL' 'no forbidden commands in script' ("found: " + ($bad -join ', ')) } else { Add-Result 'PASS' 'no forbidden commands in script' '' }

    # 2. Device.
    if (-not (Test-DeviceAttached)) {
      Add-Result 'FAIL' 'emulator-5554 attached' 'not attached; remaining checks skipped'
      exit 1
    }
    Add-Result 'PASS' 'emulator-5554 attached' ''

    # 3. Focus.
    $w = Get-Focus
    $inFront = Test-InFront $w
    Add-Result $(if ($inFront) { 'PASS' } else { 'FAIL' }) 'app in front' $(if ($w) { $w } else { 'none' })

    # 4. State without jobs.
    try {
      $st = @(Get-StateLines $false)
      $short = ($st | Where-Object { $_ -match '^(rotation|size|density|forwards|notification permission):' } | ForEach-Object { $_ -replace '\s*\(.*\)', '' }) -join '; '
      Add-Result 'PASS' 'state (jobs not read)' $short
    } catch { Add-Result 'FAIL' 'state (jobs not read)' $_.Exception.Message }

    # 5. Shot path rule (decision only, no screenshot).
    $inProj = Test-OutputPath (Join-Path $script:ProjectRoot 'x.png') '.png'
    $outside = Test-OutputPath (Join-Path ([IO.Path]::GetTempPath()) 'emu-selftest.png') '.png'
    $relative = Test-OutputPath 'x.png' '.png'
    if (-not $inProj.Ok -and $outside.Ok -and -not $relative.Ok) { Add-Result 'PASS' 'shot path rule' 'project and relative paths refused, temp path allowed' }
    else { Add-Result 'FAIL' 'shot path rule' "project ok=$($inProj.Ok), temp ok=$($outside.Ok), relative ok=$($relative.Ok)" }

    # 6. Refusals print their reason, and the subcommand is case-sensitive (runs this script).
    $o1 = @(& $PSCommandPath wait x *>&1 | ForEach-Object { "$_" }); $c1 = $LASTEXITCODE
    $o2 = @(& $PSCommandPath TAPPAGE 1 1 -DryRun *>&1 | ForEach-Object { "$_" }); $c2 = $LASTEXITCODE
    $ok12 = ($c1 -eq 1 -and ($o1 -join ' ') -match 'ERROR: seconds must be') -and ($c2 -eq 1 -and ($o2 -join ' ') -match 'ERROR: unknown subcommand')
    Add-Result $(if ($ok12) { 'PASS' } else { 'FAIL' }) 'errors print reason; case-sensitive' "wait x -> exit $c1; TAPPAGE -> exit $c2"

    # 7. Move guard, on a made-up screen (no device involved).
    Import-OwnStrings
    function New-FakeNode($Id, $Parent, $Text, $Click, $X1, $Y1, $X2, $Y2) {
      [pscustomobject]@{ Id = $Id; Parent = $Parent; Depth = $(if ($Parent -lt 0) { 0 } else { 1 }); Class = 'android.view.View'; Short = 'View'; Pkg = $script:Pkg
        Text = $Text; Desc = ''; Clickable = $Click; Enabled = $true; Checkable = $false; Checked = $false; Selected = $false; Scrollable = $false
        X1 = $X1; Y1 = $Y1; X2 = $X2; Y2 = $Y2; IsWeb = $false; InWeb = $false; WebAncestor = $false }
    }
    $undo = @($script:MoveLabels)[0]; $navText = @($script:NavLabels)[0]
    $fake = [System.Collections.Generic.List[object]]::new()
    $fake.Add((New-FakeNode 0 -1 '' $false 0 0 1000 1000))
    $fake.Add((New-FakeNode 1 0 $undo $true 0 0 100 100))
    $fake.Add((New-FakeNode 2 0 'Zx Qy 12345678' $true 100 0 200 100))
    $fui = [pscustomobject]@{ Nodes = $fake; Own = @($fake); Webs = @(); WebInside = 0; Root = $fake[0] }
    $g1 = Test-TapPoint $fui 50 50
    $g2 = Test-TapPoint $fui 150 50
    $fake.Add((New-FakeNode 3 0 $navText $false 0 900 100 1000))
    $fui = [pscustomobject]@{ Nodes = $fake; Own = @($fake); Webs = @(); WebInside = 0; Root = $fake[0] }
    $g3 = Test-TapPoint $fui 150 50
    $okg = (-not $g1.Ok) -and (-not $g2.Ok) -and $g3.Ok
    Add-Result $(if ($okg) { 'PASS' } else { 'FAIL' }) 'move guard (made-up screen)' "'$undo' refused=$(-not $g1.Ok); unlabelled control without tabs refused=$(-not $g2.Ok); with tabs allowed=$($g3.Ok)"

    if (-not $inFront) {
      foreach ($n in 'own report', 'own masks texts not from the app', 'own excludes WebView','tap decision: own control', 'tap decision: WebView point', 'swipe decision: WebView start', 'foreign input check') { Add-Result 'SKIP' $n 'app not in front' }
    } else {
      Import-OwnStrings
      $ui = Get-Ui
      # The WebView fills in its inner nodes lazily; dump again so the exclusion is really exercised.
      for ($r = 0; $r -lt 2 -and $ui.Webs.Count -gt 0 -and $ui.WebInside -eq 0; $r++) { Start-Sleep -Seconds 1; $ui = Get-Ui }
      $rep = Get-OwnReport $ui $w
      $clk = @($ui.Own | Where-Object { $_.Clickable }).Count
      Add-Result 'PASS' 'own report' "$($ui.Own.Count) own node(s), $clk clickable, $($rep.Records.Count) line(s), webview: $($ui.Webs.Count)"

      # Nothing from a WebView may be in the report: not as a node, and not as a text.
      $leakNodes = @($rep.Records | Where-Object { $_.Node.IsWeb -or $_.Node.InWeb }).Count
      $webTexts = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
      foreach ($n in $ui.Nodes) { if ($n.InWeb) { foreach ($v in @($n.Text, $n.Desc)) { if ($v -and $v.Trim().Length -ge 2) { [void]$webTexts.Add($v.Trim()) } } } }
      # Every label value printed in the report, compared whole against the page's texts.
      $printed = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
      foreach ($line in $rep.Lines) { foreach ($m in [regex]::Matches($line, '(?:text|desc|in)="([^"]*)"')) { foreach ($part in ($m.Groups[1].Value -split ', | \| ')) { [void]$printed.Add($part) } } }
      $leakTexts = 0
      foreach ($t in $webTexts) { if (-not (Resolve-OwnText $t) -and $t -notmatch '^\d{1,4}$' -and $printed.Contains($t)) { $leakTexts++ } }
      $unmasked = 0
      foreach ($r in $rep.Records) {
        foreach ($v in @($r.Node.Text, $r.Node.Desc)) {
          if (-not $v) { continue }
          $lab = Get-SafeLabel $v
          foreach ($part in ($lab -split ', ')) { if ($part -notmatch '^<data len=\d+>$' -and $part -notmatch '^\d{1,4}$' -and -not (Resolve-OwnText $part)) { $unmasked++ } }
        }
      }
      Add-Result $(if ($unmasked -eq 0) { 'PASS' } else { 'FAIL' }) 'own masks texts not from the app' "unmasked: $unmasked"
      if ($ui.Webs.Count -eq 0) {
        Add-Result 'SKIP' 'own excludes WebView' 'no WebView on screen'
      } elseif ($ui.WebInside -eq 0) {
        Add-Result 'SKIP' 'own excludes WebView' 'WebView present but it exposed no inner nodes (3 dumps)'
      } else {
        $st2 = if ($leakNodes -eq 0 -and $leakTexts -eq 0) { 'PASS' } else { 'FAIL' }
        Add-Result $st2 'own excludes WebView' "WebView inner nodes: $($ui.WebInside); in report: $leakNodes node(s), $leakTexts page text(s)"
      }

      # Tap decision on an own control: the first clickable own control outside the WebView.
      $own1 = $ui.Own | Where-Object { $_.Clickable -and $_.Enabled -and -not $_.WebAncestor } | Where-Object {
        $c = Get-Center $_; -not (@($ui.Webs | Where-Object { Test-Inside $_ $c[0] $c[1] }).Count) } | Select-Object -First 1
      if ($own1) {
        $c = Get-Center $own1
        $d = Test-TapPoint $ui $c[0] $c[1]
        Add-Result $(if ($d.Ok) { 'PASS' } else { 'FAIL' }) 'tap decision: own control' "($($c[0]),$($c[1])) $(if ($d.Ok) { 'allowed' } else { 'refused: ' + $d.Reason })"
      } else { Add-Result 'SKIP' 'tap decision: own control' 'no clickable own control on screen' }

      # Tap and swipe decisions on a point in the WebView: must be refused.
      if ($ui.Webs.Count -gt 0) {
        $wv = $ui.Webs | Sort-Object -Property @{ Expression = { ($_.X2 - $_.X1) * ($_.Y2 - $_.Y1) } } -Descending | Select-Object -First 1
        $c = Get-Center $wv
        $d = Test-TapPoint $ui $c[0] $c[1]
        Add-Result $(if (-not $d.Ok) { 'PASS' } else { 'FAIL' }) 'tap decision: WebView point' "($($c[0]),$($c[1])) $(if ($d.Ok) { 'ALLOWED (wrong)' } else { 'refused' })"
        $s = Test-SwipePoint $ui $c[0] $c[1] $true
        Add-Result $(if (-not $s.Ok) { 'PASS' } else { 'FAIL' }) 'swipe decision: WebView start' "($($c[0]),$($c[1])) $(if ($s.Ok) { 'ALLOWED (wrong)' } else { 'refused' })"
      } else {
        Add-Result 'SKIP' 'tap decision: WebView point' 'no WebView on screen'
        Add-Result 'SKIP' 'swipe decision: WebView start' 'no WebView on screen'
      }

      # A point on no control at all (the window's last pixel row is the system bar area or empty).
      $none = Test-TapPoint $ui ($ui.Root.X2 + 5) ($ui.Root.Y2 + 5)
      Add-Result $(if (-not $none.Ok) { 'PASS' } else { 'FAIL' }) 'tap decision: outside window' $(if ($none.Ok) { 'ALLOWED (wrong)' } else { 'refused' })

      # Foreign input check runs (1 s).
      $fi = Test-ForeignInput
      Add-Result 'PASS' 'foreign input check' $(if ($fi) { 'input seen (would refuse)' } else { 'quiet for 1 s' })
    }

    $fails = @($results | Where-Object { $_.S -eq 'FAIL' }).Count
    $passes = @($results | Where-Object { $_.S -eq 'PASS' }).Count
    $skips = @($results | Where-Object { $_.S -eq 'SKIP' }).Count
    "selftest: $passes passed, $fails failed, $skips skipped (nothing was tapped)"
    exit $(if ($fails) { 1 } else { 0 })
  }

  default { Fail 1 "unknown subcommand '$Sub' (see: .\tools\emu.ps1 help)" }
}
