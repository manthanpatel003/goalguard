# Changes GoalGuard's Instagram limits from this laptop. The phone must be connected by USB, unlocked, with USB debugging on.
param(
    [ValidateSet('menu', 'show', 'set', 'setup', 'release', 'easy', 'easyoff')][string]$Command = 'menu',
    [int]$Daily, [int]$Session, [int]$Break, [string]$Serial, [switch]$Yes
)
$ErrorActionPreference = 'Stop'

function Find-Adb {
    # The same places GoalGuard Control looks in, including its settings.json.
    $places = @($env:GOALGUARD_ADB)
    $settings = Join-Path $PSScriptRoot 'control\settings.json'
    if (Test-Path $settings) { try { $places += (Get-Content $settings -Raw | ConvertFrom-Json).adb } catch { } }
    $places += "$env:ANDROID_HOME\platform-tools\adb.exe", "$PSScriptRoot\control\platform-tools\adb.exe", "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    foreach ($p in $places) { if ($p -and (Test-Path $p)) { return $p } }
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if ($found) { return $found.Source }
    throw 'adb was not found. Install Android platform-tools or set ANDROID_HOME.'
}

$adb = Find-Adb
if (-not $Serial) {
    $ready = @(& $adb devices | Where-Object { $_ -match "`tdevice$" } | ForEach-Object { ($_ -split "`t")[0] })
    if ($ready.Count -eq 0) { Write-Host 'No phone found. Connect it by USB, unlock it and allow this computer.'; exit 1 }
    if ($ready.Count -gt 1) { Write-Host "More than one phone is connected. Add -Serial with one of: $($ready -join ', ')"; exit 1 }
    $Serial = $ready[0]
}

function Send-Command([string]$Action, [string[]]$Extras = @()) {
    # -f 32 also reaches GoalGuard if it was stopped.
    $out = (& $adb -s $Serial shell am broadcast -f 32 -n com.goalguard.app/.LaptopReceiver -a "com.goalguard.app.$Action" @Extras) -join ' '
    if ($out -match 'data="([^"]*)"') { return $Matches[1] }
    Write-Host 'GoalGuard did not answer. Unlock the phone, check the cable, and make sure GoalGuard is installed.'
    exit 1
}

function Show-Limits([string]$Answer) {
    if ($Answer -match 'daily=(\d+) session=(\d+) break=(\d+)') {
        Write-Host "Instagram: $($Matches[1]) min a day, $($Matches[2]) min at a time, then a $($Matches[3]) min break."
    } else { Write-Host $Answer; $script:failed = $true }
}

function Set-Limits($D, $S, $B) {
    $extras = @()
    if ($D) { $extras += '--ei', 'daily', "$D" }
    if ($S) { $extras += '--ei', 'session', "$S" }
    if ($B) { $extras += '--ei', 'break', "$B" }
    Show-Limits (Send-Command 'LIMITS' $extras)
}

function Read-Minutes([string]$Question) {
    $answer = Read-Host "$Question (Enter keeps it)"
    if ($answer -match '^\d+$') { return [int]$answer }
    return 0
}

# Makes GoalGuard the phone's manager (Device Owner). Removes nothing: while the phone still has accounts, it stops here.
function Start-Setup {
    $accounts = (& $adb -s $Serial shell dumpsys account) -join "`n"
    $found = @([regex]::Matches($accounts, 'Account \{name=.*?, type=([^}]+)\}') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
    if ($found.Count) { Write-Host "Nothing was changed. The phone still has accounts: $($found -join ', ')"; $script:failed = $true; return }
    if (-not $Yes -and (Read-Host "GoalGuard will manage phone $Serial until 'release'. Type YES to go on") -cne 'YES') { Write-Host 'Nothing changed.'; return }
    $out = (& $adb -s $Serial shell "dpm set-device-owner com.goalguard.app/.AdminReceiver 2>&1") -join ' '
    if ($out -notmatch 'Success') { Write-Host "Android refused, nothing was changed. If the phone has just started, wait a minute and try again. Android said: $(($out -split '\s+at com\.')[0])"; $script:failed = $true; return }
    & $adb -s $Serial shell appops set com.goalguard.app GET_USAGE_STATS allow
    Write-Host 'GoalGuard now manages this phone. To undo it: & ".\GoalGuard limits.cmd" release'
}

$failed = $false
switch ($Command) {
    'show' { Show-Limits (Send-Command 'LIMITS') }
    'set' { Set-Limits $Daily $Session $Break }
    # Works without Accessibility access and with every account in place: DNS blocks adult websites, GoalGuard locks Instagram.
    'easy' {
        # Also refreshes an admin entry from an older version, which could not lock the screen yet.
        & $adb -s $Serial shell dpm set-active-admin --user 0 com.goalguard.app/.AdminReceiver | Out-Null
        & $adb -s $Serial shell pm grant com.goalguard.app android.permission.WRITE_SECURE_SETTINGS
        $answer = Send-Command 'FILTER_ON'; Write-Host $answer; if ($answer -like 'error*') { $failed = $true }
    }
    'easyoff' {
        $answer = Send-Command 'FILTER_OFF'; Write-Host $answer
        if ($answer -like 'error*') { $failed = $true } else { & $adb -s $Serial shell pm revoke com.goalguard.app android.permission.WRITE_SECURE_SETTINGS }
    }
    'setup' { Start-Setup }
    'release' { $answer = Send-Command 'RELEASE'; Write-Host $answer; if ($answer -like 'error*') { $failed = $true } }
    'menu' {
        Show-Limits (Send-Command 'LIMITS')
        $d = Read-Minutes 'Minutes a day'
        $s = Read-Minutes 'Minutes at a time'
        $b = Read-Minutes 'Break between sessions in minutes'
        if ($d -or $s -or $b) { Set-Limits $d $s $b } else { Write-Host 'Nothing changed.' }
    }
}
if ($failed) { exit 1 }
