<#
.SYNOPSIS
  Android 端末へ配置するための開発環境を確認する。-Fix で足りない Android SDK パッケージを入れる。

.EXAMPLE
  .\tools\android\doctor.cmd
  .\tools\android\doctor.cmd -Fix
#>
[CmdletBinding()]
param(
    # sdkmanager で必要な SDK パッケージを入れる（ライセンスへの同意を求められたら内容を読んで答える）
    [switch]$Fix
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')
# エラーは 1 行で表示して終了コード 1 で終える
trap { Write-Host "エラー: $($_.Exception.Message)" -ForegroundColor Red; exit 1 }

# アプリのビルドに必要な SDK パッケージ（compileSdk 37.1 / AGP 9.4 の既定 Build Tools）
$requiredPackages = @('platform-tools', 'platforms;android-37.1', 'build-tools;37.0.0')
$script:problems = 0

function Report([bool]$Ok, [string]$Name, [string]$Detail, [string]$Hint) {
    if ($Ok) {
        Write-Host ("[OK] {0,-14} {1}" -f $Name, $Detail) -ForegroundColor Green
    } else {
        Write-Host ("[NG] {0,-14} {1}" -f $Name, $Detail) -ForegroundColor Yellow
        if ($Hint) { Write-Host "     → $Hint" }
        $script:problems++
    }
}

function Test-SdkPackage([string]$Sdk, [string]$Package) {
    # 'platforms;android-37.1' → <sdk>/platforms/android-37.1
    $dir = $Sdk
    foreach ($part in $Package.Split(';')) { $dir = Join-Path $dir $part }
    return (Test-Path $dir)
}

# --- Git ---
$git = Get-Command git -ErrorAction SilentlyContinue
if ($git) { Report $true 'Git' (Invoke-Capture git --version).text '' }
else { Report $false 'Git' '見つかりません' 'winget install Git.Git' }

# --- JDK（17 以上。リポジトリは 21 で確認） ---
$jdk = Find-Jdk
if ($null -eq $jdk) {
    Report $false 'JDK' '見つかりません' 'winget install Microsoft.OpenJDK.21（または Android Studio を入れると同梱の JDK を使います）'
} else {
    $javaExe = 'java'
    if ($jdk) { $javaExe = Join-Path (Join-Path $jdk 'bin') 'java' }
    $v = (Invoke-Capture $javaExe -version).text
    $major = 0
    if ($v -match 'version "(\d+)') { $major = [int]$Matches[1] }
    $where = 'PATH'
    if ($jdk) { $where = $jdk }
    Report ($major -ge 17) 'JDK' "$major（$where）" 'JDK 17 以上が必要です。winget install Microsoft.OpenJDK.21'
}

# --- Android SDK ---
$sdk = Find-AndroidSdk
if (-not $sdk) {
    Report $false 'Android SDK' '見つかりません' 'winget install Google.AndroidStudio → 初回起動のウィザードで SDK を入れる（既定: %LOCALAPPDATA%\Android\Sdk）'
} else {
    Report $true 'Android SDK' $sdk ''
    $missing = @($requiredPackages | Where-Object { -not (Test-SdkPackage $sdk $_) })
    if ($missing.Count -gt 0 -and $Fix) {
        $sdkmanager = $null
        foreach ($n in @('sdkmanager.bat', 'sdkmanager')) {
            $p = Join-Path (Join-Path (Join-Path (Join-Path $sdk 'cmdline-tools') 'latest') 'bin') $n
            if (Test-Path $p) { $sdkmanager = $p; break }
        }
        if (-not $sdkmanager) {
            Write-Host '     sdkmanager がありません。Android Studio の SDK Manager → SDK Tools で「Android SDK Command-line Tools (latest)」を入れてから再実行してください' -ForegroundColor Yellow
        } else {
            Write-Step "SDK パッケージを入れます: $($missing -join ', ')"
            Initialize-Toolchain
            Invoke-Native $sdkmanager "--sdk_root=$sdk" --licenses
            Invoke-Native $sdkmanager "--sdk_root=$sdk" @missing
            $missing = @($requiredPackages | Where-Object { -not (Test-SdkPackage $sdk $_) })
        }
    }
    foreach ($pkg in $requiredPackages) {
        Report (-not ($missing -contains $pkg)) $pkg '' 'tools\android\doctor.cmd -Fix で入れられます（Android Studio の SDK Manager からでも可）'
    }
}

# --- 端末 ---
$adb = $null
try { $adb = Find-Adb } catch { }
if ($adb) {
    $devices = @()
    try { $devices = @(Get-AdbDevices $adb) } catch { }
    $ready = @($devices | Where-Object state -eq 'device')
    if ($ready.Count -gt 0) {
        Report $true '端末' (($ready | ForEach-Object serial) -join ', ') ''
    } elseif ($devices.Count -gt 0) {
        Report $false '端末' "$($devices[0].serial)（$($devices[0].state)）" (Get-StateHint $devices[0])
    } else {
        Report $false '端末' 'つながっていません' 'USB でつなぎ「USB デバッグ」を有効にする。ワイヤレスは tools/android/README.md を参照'
    }
} else {
    Report $false '端末' 'adb がないため確認できません' 'SDK の platform-tools を入れてください'
}

# --- Node.js（PC 側サーバーを使うアプリ向け） ---
$node = Get-Command node -ErrorAction SilentlyContinue
if ($node) {
    $nv = (Invoke-Capture node --version).text
    $nmajor = 0
    if ($nv -match '^v(\d+)') { $nmajor = [int]$Matches[1] }
    Report ($nmajor -ge 22) 'Node.js' $nv 'Node.js 22 以上が必要です。winget install OpenJS.NodeJS.LTS'
} else {
    Report $false 'Node.js' '見つかりません（PC 側サーバーを使うアプリで必要）' 'winget install OpenJS.NodeJS.LTS'
}

# --- 配置できるアプリ ---
$apps = @(Get-AndroidApps (Resolve-RepoRoot $PSScriptRoot))
Report ($apps.Count -gt 0) '配置対象' (($apps | ForEach-Object Name) -join ', ') ''

Write-Host ''
if ($script:problems -eq 0) {
    Write-Host '準備完了です。tools\android\deploy.cmd <アプリ番号> で端末に配置できます' -ForegroundColor Green
} else {
    Write-Host "要対応: $($script:problems) 件" -ForegroundColor Yellow
    exit 1
}
