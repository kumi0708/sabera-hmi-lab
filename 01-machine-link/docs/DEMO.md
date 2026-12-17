# Machine Link SIM の動作確認

Windows PowerShell、リポジトリ直下、既存の依存関係とAndroid SDKを使用。専用エミュレーターを起動し、シリアルを実際の値に合わせる。

```powershell
.\01-machine-link\android\gradlew.bat -p 01-machine-link/android testDebugUnitTest :app:assembleDebug
$env:ADB="$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $env:ADB devices
$serial="emulator-5584"
& $env:ADB -s $serial install -r 01-machine-link/android/app/build/outputs/apk/debug/app-debug.apk
.\node_modules\.bin\tsx.cmd 01-machine-link/desktop/tools/android-demo.ts $serial
```

自動デモは対象アプリを再起動し、専用サーバーと一時転送を使う。画面を解除しておき、実行中に他アプリを開かない。既存の8701転送がある場合は上書きしない。

手動の場合は自動デモの代わりに次の2行を実行。

```powershell
& $env:ADB -s $serial reverse tcp:8701 tcp:8701
npm.cmd start -w 01-machine-link/desktop
```

監視画面のURLをPCで開き、AndroidのMachine Link SIMにコードを入力。速度75%→アーム→開始確認→PCでジャム→原因解消→Androidでリセット→再アーム→開始確認→停止。終了後はCtrl+Cでサーバーを終了し、自分で設定した転送を `& $env:ADB -s $serial reverse --remove tcp:8701` で解除する。仮想設備専用。
