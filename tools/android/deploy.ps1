<#
.SYNOPSIS
  アプリをビルドして、USB またはワイヤレスでつないだ Android 端末にインストールし、起動する。

.EXAMPLE
  .\tools\android\deploy.cmd 01
  .\tools\android\deploy.cmd machine-link -Pull -Logcat
  .\tools\android\deploy.cmd 01 -Connect 192.168.1.23:37155
#>
[CmdletBinding()]
param(
    # アプリの番号（01）、名前（machine-link）、フォルダ名（01-machine-link）。省略時は Android アプリが 1 つならそれを使う
    [Parameter(Position = 0)][string]$App,
    # 複数台つないでいるときの端末シリアル（adb devices の左列）
    [string]$Device,
    # ワイヤレスデバッグの接続先（IP:ポート）。adb connect してから配置する
    [string]$Connect,
    # 配置前に現在のブランチを git pull --ff-only する（クラウドで書いた変更を取り込む）
    [switch]$Pull,
    # 配置前に単体テストを実行する
    [switch]$Test,
    # インストールだけして起動しない
    [switch]$NoLaunch,
    # 起動後にアプリのログを表示し続ける（Ctrl+C で終了）
    [switch]$Logcat
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')
# エラーは 1 行で表示して終了コード 1 で終える
trap { Write-Host "エラー: $($_.Exception.Message)" -ForegroundColor Red; exit 1 }

$repoRoot = Resolve-RepoRoot $PSScriptRoot

if ($Pull) {
    Write-Step 'git pull --ff-only'
    Invoke-Native git -C $repoRoot pull --ff-only
}

$appDir = Resolve-AndroidApp $repoRoot $App
$config = Read-DeployConfig $appDir
Write-Step "対象: $(Split-Path (Split-Path $appDir -Parent) -Leaf) ($($config.applicationId))"

Initialize-Toolchain
$adb = Find-Adb

if ($Connect) {
    Write-Step "adb connect $Connect"
    $out = (Invoke-Capture $adb connect $Connect).text
    Write-Host $out
    if ($out -notmatch '(already )?connected to') { throw "端末に接続できませんでした: $Connect（先に adb pair が必要な場合があります。tools/android/README.md を参照）" }
    if (-not $Device) { $Device = $Connect }
}

$serial = Select-Device $adb $Device
# Gradle の installDebug も ANDROID_SERIAL の端末に入れる
$env:ANDROID_SERIAL = $serial
Write-Step "端末: $serial"

$tasks = @()
if ($Test) { $tasks += ':app:testDebugUnitTest' }
$tasks += ':app:installDebug'
Write-Step "ビルドとインストール: $($tasks -join ' ')"
Invoke-Gradle $appDir $tasks

foreach ($port in $config.reversePorts) {
    Write-Step "adb reverse tcp:$port tcp:$port"
    Invoke-Native $adb -s $serial reverse "tcp:$port" "tcp:$port"
}

if ($NoLaunch) {
    Write-Step '完了（起動は省略）'
    return
}

Write-Step '起動'
Invoke-Native $adb -s $serial shell monkey -p $config.applicationId -c android.intent.category.LAUNCHER 1 | Out-Null
Write-Host "完了: $($config.applicationId) を $serial で起動しました" -ForegroundColor Green
if ($config.reversePorts.Count -gt 0) {
    Write-Host "PC 側のサーバーが必要なアプリは、PC でサーバーを起動しておいてください（ポート: $($config.reversePorts -join ', ')）"
}

if ($Logcat) {
    Watch-AppLog $adb $serial $config.applicationId
}
