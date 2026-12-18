# Windowsでの実機なし検証

リポジトリ直下のPowerShellで実行する。既存のNode.js、npmワークスペース依存、JDK、Android SDKと専用のAndroidエミュレーターを使う。SABERA、実投影機、外部設備を接続する必要はない。

## PC

```powershell
npm.cmd run typecheck
npm.cmd run build
npm.cmd test
.\node_modules\.bin\tsx.cmd tools/verify-pc.mts
.\node_modules\.bin\tsx.cmd tools/verify-pc.mts --soak
```

最後の2行は10作品のサーバーをローカルの空きポートで並行起動する。ビルド済みのHTMLとJSの配信、ブラウザー役の認証、Android役のペアリング、WebSocketのメッセージを検証する。テスト中に表示されるURL、コード、トークンは共有しない。

`--soak` では30分間、各作品で2接続が維持されるかを毎秒確認する。01は仮想設備3台を動かし、毎分の処理個数とNode.jsプロセス全体のメモリ使用量を表示する。02・06・08には毎秒入力する。これはPCサーバーの負荷試験で、各作品の全操作を30分繰り返す試験や実機の性能測定は含まない。

## Android

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ADB = "$env:ANDROID_HOME\platform-tools\adb.exe"
foreach ($dir in Get-ChildItem ??-*/android -Directory) {
    & (Join-Path $dir.FullName gradlew.bat) -p $dir.FullName '-Pandroid.builder.sdkDownload=false' testDebugUnitTest :app:assembleDebug :app:lintDebug
    if ($LASTEXITCODE -ne 0) { throw $dir.FullName }
}
.\node_modules\.bin\tsx.cmd tools/verify-android-bridge.mts
& $env:ADB devices
.\node_modules\.bin\tsx.cmd tools/verify-emulator.mts emulator-5584
```

- `verify-android-bridge.mts` は01・05・07のPCサーバーを起動し、通常スキップされるJVM結合テストも含めて各アプリのテストを再実行する。引数に `ML`、`PD`、`HW` を指定して絞り込める。
- `verify-emulator.mts` は専用の起動済みAVDのシリアルを指定する。画面ロックを解除し、他の操作をしない。デバッグAPKを上書きインストールし、起動、ホーム復帰、7作品のPC接続を確認する。対象アプリにテスト用ペアリング情報が保存される。テスト終了時には対象アプリを停止し、自分で作ったポート転送を解除する。シリアルの後に `02 03` のように対象を指定できる。
- 7作品の手動接続では、対象のPCサーバーを起動し、対応ポートをadb reverseで転送する。Androidの「接続」（06・09は「設定」）でPC端末に表示された6桁のコードを入力する。サーバー再起動後は新しいコードを使う。

## 検証範囲

03の3D描画と10のグラフはPCシミュレーション。Androidから届いた設備IDや入力ソースは別表示する。08ではAndroidシーンをPCの既存エフェクトに対応付ける。04のcriticalはAndroidの最高区分HIGHで示し、詳細には元の区分を残す。09は研究用の仮想交差点のみ。実交通の判断には使えない。

起動・接続試験は全画面の目視、長時間の安定性、実機のセンサーやBLE、視認性、実投影の検証を含まない。
