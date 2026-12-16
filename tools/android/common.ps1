# deploy.ps1 / doctor.ps1 の共通処理。Windows PowerShell 5.1 と PowerShell 7 の両方で動かす
# （5.1 が日本語を正しく読むよう、このフォルダの .ps1 は BOM 付き UTF-8 で保存する）

$script:OnWindows = ($env:OS -eq 'Windows_NT')

function Write-Step([string]$Message) {
    Write-Host "==> $Message" -ForegroundColor Cyan
}

# 外部コマンドを実行し、失敗したら止める
function Invoke-Native {
    $exe = $args[0]
    $rest = @()
    if ($args.Count -gt 1) { $rest = $args[1..($args.Count - 1)] }
    & $exe @rest
    if ($LASTEXITCODE -ne 0) { throw "コマンドが失敗しました（終了コード $LASTEXITCODE）: $exe $($rest -join ' ')" }
}

# 外部コマンドの標準出力と標準エラーをまとめて文字列で受け取る（失敗しても止めない）
# Windows PowerShell 5.1 は Stop 指定のまま 2>&1 すると例外になるため、ここだけ Continue にする
function Invoke-Capture {
    $ErrorActionPreference = 'Continue'
    $exe = $args[0]
    $rest = @()
    if ($args.Count -gt 1) { $rest = $args[1..($args.Count - 1)] }
    $text = & $exe @rest 2>&1 | ForEach-Object { "$_" } | Out-String
    return [pscustomobject]@{ text = $text.Trim(); code = $LASTEXITCODE }
}

# リポジトリの場所の長さが Windows のパス上限に収まるか（長いパスが有効なら常に可）
function Test-RepoPathLength([int]$RootLength, [bool]$LongPathsEnabled) {
    return ($LongPathsEnabled -or $RootLength -le 45)
}

function Resolve-RepoRoot([string]$ScriptDir) {
    return (Split-Path (Split-Path $ScriptDir -Parent) -Parent)
}

# Android アプリを持つフォルダ（NN-name/android/deploy.properties があるもの）の一覧
function Get-AndroidApps([string]$RepoRoot) {
    Get-ChildItem -Path $RepoRoot -Directory |
        Where-Object { $_.Name -match '^\d\d-' -and (Test-Path (Join-Path (Join-Path $_.FullName 'android') 'deploy.properties')) } |
        Sort-Object Name
}

function Resolve-AndroidApp([string]$RepoRoot, [string]$Name) {
    $apps = @(Get-AndroidApps $RepoRoot)
    if ($apps.Count -eq 0) { throw 'android/deploy.properties を持つアプリが見つかりません' }
    if (-not $Name) {
        if ($apps.Count -eq 1) { return (Join-Path $apps[0].FullName 'android') }
        throw "アプリを指定してください: $(($apps | ForEach-Object Name) -join ', ')"
    }
    # 完全一致 → 番号（01）→ 番号を除いた名前（machine-link）→ 一部分（machine）の順に探す
    $hits = @($apps | Where-Object { $_.Name -eq $Name })
    if ($hits.Count -eq 0) { $hits = @($apps | Where-Object { $_.Name -like "$Name-*" -and $Name -match '^\d\d$' }) }
    if ($hits.Count -eq 0) { $hits = @($apps | Where-Object { $_.Name.Substring(3) -eq $Name }) }
    if ($hits.Count -eq 0) { $hits = @($apps | Where-Object { $_.Name.Substring(3).Contains($Name.ToLower()) }) }
    if ($hits.Count -ne 1) {
        throw "アプリ '$Name' を 1 つに決められません。候補: $(($apps | ForEach-Object Name) -join ', ')"
    }
    return (Join-Path $hits[0].FullName 'android')
}

function Read-DeployConfig([string]$AndroidDir) {
    $map = @{}
    foreach ($line in Get-Content -Encoding UTF8 (Join-Path $AndroidDir 'deploy.properties')) {
        $t = $line.Trim()
        if ($t -eq '' -or $t.StartsWith('#')) { continue }
        $i = $t.IndexOf('=')
        if ($i -gt 0) { $map[$t.Substring(0, $i).Trim()] = $t.Substring($i + 1).Trim() }
    }
    if (-not $map['applicationId']) { throw "deploy.properties に applicationId がありません: $AndroidDir" }
    $ports = @()
    if ($map['reversePorts']) {
        $ports = @($map['reversePorts'].Split(',') | ForEach-Object { $_.Trim() } | Where-Object { $_ -match '^\d+$' })
    }
    return [pscustomobject]@{ applicationId = $map['applicationId']; reversePorts = $ports }
}

# Android SDK の場所。ANDROID_HOME → ANDROID_SDK_ROOT → 既定のインストール先
function Find-AndroidSdk {
    $candidates = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
    if ($script:OnWindows) { $candidates += (Join-Path (Join-Path $env:LOCALAPPDATA 'Android') 'Sdk') }
    elseif ($env:HOME) { $candidates += @((Join-Path $env:HOME 'Library/Android/sdk'), (Join-Path $env:HOME 'Android/Sdk')) }
    foreach ($c in $candidates) {
        if ($c -and (Test-Path (Join-Path $c 'platform-tools'))) { return $c }
    }
    return $null
}

# JDK の場所。JAVA_HOME → PATH の java → Android Studio 同梱の JBR
function Find-Jdk {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin'))) { return $env:JAVA_HOME }
    if (Get-Command java -ErrorAction SilentlyContinue) { return '' }  # PATH で見つかる
    $jbr = @()
    if ($script:OnWindows) {
        $jbr += (Join-Path $env:ProgramFiles 'Android\Android Studio\jbr')
        $jbr += (Join-Path $env:LOCALAPPDATA 'Programs\Android Studio\jbr')
    } else {
        $jbr += '/Applications/Android Studio.app/Contents/jbr/Contents/Home'
    }
    foreach ($j in $jbr) { if (Test-Path (Join-Path $j 'bin')) { return $j } }
    return $null
}

# Gradle と adb が使う環境変数を、見つかった場所で補う（このプロセス内だけ）
function Initialize-Toolchain {
    $sdk = Find-AndroidSdk
    if (-not $sdk) { throw 'Android SDK が見つかりません。tools\android\doctor.cmd を実行して準備してください' }
    if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = $sdk }
    $jdk = Find-Jdk
    if ($null -eq $jdk) { throw 'JDK が見つかりません。tools\android\doctor.cmd を実行して準備してください' }
    if ($jdk -and -not $env:JAVA_HOME) { $env:JAVA_HOME = $jdk }
}

function Find-Adb {
    $sdk = Find-AndroidSdk
    if ($sdk) {
        $name = 'adb'
        if ($script:OnWindows) { $name = 'adb.exe' }
        $p = Join-Path (Join-Path $sdk 'platform-tools') $name
        if (Test-Path $p) { return $p }
    }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw 'adb が見つかりません（Android SDK Platform-Tools）。tools\android\doctor.cmd を実行してください'
}

# adb devices の結果を [serial, state] の一覧で返す
function Get-AdbDevices([string]$Adb) {
    $lines = & $Adb devices
    if ($LASTEXITCODE -ne 0) { throw 'adb devices が失敗しました' }
    foreach ($l in $lines) {
        if ($l -match '^(\S+)\s+(device|unauthorized|offline|authorizing|no permissions.*)$') {
            [pscustomobject]@{ serial = $Matches[1]; state = $Matches[2] }
        }
    }
}

function Select-Device([string]$Adb, [string]$Wanted) {
    $all = @(Get-AdbDevices $Adb)
    if ($Wanted) {
        $d = @($all | Where-Object serial -eq $Wanted)
        if ($d.Count -eq 0) { throw "端末 $Wanted がつながっていません。adb devices を確認してください" }
        if ($d[0].state -ne 'device') { throw (Get-StateHint $d[0]) }
        return $Wanted
    }
    $ready = @($all | Where-Object state -eq 'device')
    if ($ready.Count -eq 1) { return $ready[0].serial }
    if ($ready.Count -gt 1) {
        throw "複数の端末がつながっています。-Device で指定してください: $(($ready | ForEach-Object serial) -join ', ')"
    }
    if ($all.Count -gt 0) { throw (Get-StateHint $all[0]) }
    throw '端末が見つかりません。USB でつなぎ、開発者向けオプションの「USB デバッグ」を有効にしてください（ワイヤレスは -Connect IP:ポート）'
}

function Get-StateHint($d) {
    switch -Wildcard ($d.state) {
        'unauthorized' { return "端末 $($d.serial) が未許可です。端末の画面に出た「USB デバッグを許可しますか？」で許可してください" }
        'offline' { return "端末 $($d.serial) が offline です。ケーブルを挿し直すか adb kill-server を試してください" }
        'no permissions*' { return "端末 $($d.serial) にアクセスする権限がありません（Linux は udev ルールが必要）" }
        default { return "端末 $($d.serial) を使えません（状態: $($d.state)）" }
    }
}

function Invoke-Gradle([string]$AndroidDir, [string[]]$Tasks) {
    $wrapper = 'gradlew'
    if ($script:OnWindows) { $wrapper = 'gradlew.bat' }
    Push-Location $AndroidDir
    try {
        Invoke-Native (Join-Path $AndroidDir $wrapper) @Tasks
    } finally {
        Pop-Location
    }
}

# アプリのプロセスのログだけを表示する（アプリを再起動したら -Logcat で付け直す）
function Watch-AppLog([string]$Adb, [string]$Serial, [string]$AppId) {
    Write-Step "logcat（$AppId、Ctrl+C で終了）"
    $appPid = ''
    for ($i = 0; $i -lt 20 -and -not $appPid; $i++) {
        $r = Invoke-Capture $Adb -s $Serial shell pidof -s $AppId
        if ($r.code -eq 0) { $appPid = $r.text }
        if (-not $appPid) { Start-Sleep -Milliseconds 250 }
    }
    if (-not $appPid) { throw "$AppId のプロセスが見つかりません（起動に失敗した可能性があります）" }
    & $Adb -s $Serial logcat -v time --pid=$appPid
}
