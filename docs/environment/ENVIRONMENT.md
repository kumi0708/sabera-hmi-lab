# 開発環境

最終確認: 2026-12-16（Windows 11 Pro 10.0.26300）

## 調査結果

| ツール | 状態 | 備考 |
| --- | --- | --- |
| JDK | Oracle JDK 21.0.1（`C:\Program Files\Java\jdk-21`） | `JAVA_HOME` は未設定。ビルド時に指定する（下記） |
| Android SDK | `%LOCALAPPDATA%\Android\Sdk` | `ANDROID_HOME` は未設定。各アプリの `local.properties` で指定 |
| SDK Platform | android-33〜36、android-37.0、**android-37.1** | 37.1 は Compose BOM 2026.12 の要件。初回ビルド時に AGP が自動導入（既存のライセンス同意ファイルを使用） |
| Build Tools | 33.0.1 / 34.0.0 / 36.0.0 | AGP 9.4.0 が必要な版は自動取得 |
| Platform Tools | adb 34.0.5 | |
| Emulator | インストール済み、WHPX 利用可 | システムイメージは android-34 google_apis x86_64 のみ |
| Command-line Tools | **未インストール**（`sdkmanager` / `avdmanager` なし） | AVD は設定ファイルを直接作成して代替 |
| Android Studio | 標準パスに無し | ビルドは Gradle Wrapper だけで可能 |
| Gradle | Wrapper で取得（9.8.0） | グローバルインストール不要 |
| Node.js / npm | 24.11.1 / 11.6.2 | PC 側（TypeScript + Vite + Three.js） |
| Python | 3.11.9 | 補助ツールのみ |
| Unity | Hub に 2019.4 / 2022.3 / 6000.6 / 7000.0a | 本プロジェクトでは必須にしない（MASTER_SPEC 3章） |
| SABERA 実機 | **なし** | G5（実機検証）は全アプリ未実施 |

## Windows でのビルド

PowerShell の例（アプリごとに `android/` で実行）:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

`android/local.properties`（コミットしない）:

```properties
sdk.dir=C\:/Users/<ユーザー名>/AppData/Local/Android/Sdk
```

`tools/setup/write-local-properties.ps1` が `%LOCALAPPDATA%\Android\Sdk` を検出して全アプリ分を生成する。

## macOS でのビルド

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)   # 17 以上
echo "sdk.dir=$HOME/Library/Android/sdk" > android/local.properties
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

`tools/setup/write-local-properties.sh` が同じ処理を行う。PC 側は `npm ci && npm test && npm run build` で OS 共通。

## 実機とエミュレーター

- エミュレーターはスマホ側 UI の確認用。**グラスはエミュレートできない**ため、グラス表示は本プロジェクトのシミュレーター（`shared/sabera-simulator`）で確認する。
- スマホと PC の接続は `adb reverse tcp:<port> tcp:<port>` を使い、PC 側サーバーはループバックだけで待ち受ける（MASTER_SPEC 5章）。
