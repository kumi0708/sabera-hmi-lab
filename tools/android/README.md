# Android 端末への配置ツール / Android device deploy tools

[日本語](#日本語) | [English](#english)

## 日本語

アプリをビルドして、つないだ Android 端末にインストールし、起動するまでを 1 コマンドで行います。Windows を主に想定し、macOS / Linux では PowerShell 7（`pwsh`）で同じスクリプトを使います。

### 最初に 1 回だけ（PC）

1. Android Studio を入れる（`winget install Google.AndroidStudio`）。初回起動のウィザードで Android SDK を入れます。同梱の JDK もこのツールが自動で使います。
2. 環境を確認し、足りない SDK パッケージを入れる。

   ```powershell
   tools\android\doctor.cmd        # 確認だけ
   tools\android\doctor.cmd -Fix   # 足りない SDK パッケージ（Platform 37.1、Build Tools 37.0.0、Platform-Tools）を入れる
   ```

   `-Fix` には Android Studio の SDK Manager → SDK Tools の「Android SDK Command-line Tools (latest)」が必要です。

3. このリポジトリを `C:\dev\sabera-hmi-lab` のような短い場所にクローンし、作業ブランチに切り替える（例: `git switch main-cvuy1n`）。ビルド出力はリポジトリ直下から最大約 210 文字になり、Windows の既定のパス上限（260 文字）に近いためです。`doctor.cmd` が場所の長さと「長いパス」の設定を確認します。

### 最初に 1 回だけ（スマホ）

1. 設定 → 端末情報 →「ビルド番号」を 7 回タップして開発者向けオプションを有効にする。
2. 開発者向けオプションで「USB デバッグ」をオンにする。
3. USB でつなぎ、スマホに出る「USB デバッグを許可しますか？」で許可する（「このパソコンを常に許可」推奨）。

ワイヤレスで使う場合（Android 11 以上、PC と同じ Wi-Fi）:

1. 開発者向けオプション →「ワイヤレス デバッグ」をオン →「ペア設定コードによるデバイスのペア設定」を開く。
2. PC で `adb pair <表示された IP:ポート> <ペア設定コード>` を実行する（初回のみ）。
3. 以後は「ワイヤレス デバッグ」画面に出る IP:ポート（ペア設定用とは別）を `-Connect` に渡します。

### 配置する

```powershell
tools\android\deploy.cmd 01                  # 01-machine-link をビルド→インストール→起動
tools\android\deploy.cmd 01 -Pull            # 先に git pull（クラウドで書いた変更を取り込む）
tools\android\deploy.cmd 01 -Test            # 先に単体テストも実行
tools\android\deploy.cmd 01 -Logcat          # 起動後にアプリのログを表示（Ctrl+C で終了）
tools\android\deploy.cmd 01 -Connect 192.168.1.23:37155   # ワイヤレス
tools\android\deploy.cmd 01 -Device R5CT1234 # 複数台つないでいるとき
```

アプリは番号（`01`）、名前（`machine-link`）、名前の一部（`machine`）のどれでも指定できます。`deploy.properties` に書いたポートは `adb reverse` で端末から PC へ転送します。PC 側サーバーが必要なアプリ（Machine Link など）は、PC でサーバーを起動しておいてください。

### アイデアから端末までの流れ

1. Claude Code（クラウドでも PC でも）にアイデアを伝え、実装してもらう。クラウドでは Android SDK が入った環境でビルドとテストまで済ませ、作業ブランチに push されます。
2. PC で `tools\android\deploy.cmd <番号> -Pull` を実行する。
3. スマホで動作を確かめ、気づいたことを Claude に伝える。

### 新しいアプリを配置対象にする

`NN-app-name/android/deploy.properties` を置くと配置対象になります（例: [01-machine-link/android/deploy.properties](../../01-machine-link/android/deploy.properties)）。

```properties
# app/build.gradle.kts と同じ値
applicationId=dev.saberahmilab.example
# 不要なら空にする（カンマ区切りで複数可）
reversePorts=8701
```

### 補足

- `.cmd` は PowerShell の実行ポリシーに関係なく `.ps1` を実行するためのものです。`.ps1` は Windows PowerShell 5.1 が日本語を正しく読めるよう BOM 付き UTF-8 で保存しています。
- `JAVA_HOME` / `ANDROID_HOME` が未設定でも、Android Studio の既定の場所（同梱 JDK、`%LOCALAPPDATA%\Android\Sdk`）を探して使います。
- 確認状況: スクリプトは Linux 上の PowerShell 7 で、実際の Android SDK と、端末の代わりに応答する偽の `adb` で確認しました。PSScriptAnalyzer 1.25.0 の互換性ルール（Windows PowerShell 5.1 の構文・コマンド・型）で違反 0 件です。Windows 上での実行と実際の端末へのインストールは未確認です。

## English

Builds an app, installs it on a connected Android phone and launches it with one command. Windows is the main target; on macOS and Linux, run the same scripts with PowerShell 7 (`pwsh`).

### One-time setup (PC)

1. Install Android Studio (`winget install Google.AndroidStudio`). Its first-run wizard installs the Android SDK, and these tools also use its bundled JDK automatically.
2. Check the environment and install missing SDK packages.

   ```powershell
   tools\android\doctor.cmd        # check only
   tools\android\doctor.cmd -Fix   # install missing SDK packages (Platform 37.1, Build Tools 37.0.0, Platform-Tools)
   ```

   `-Fix` needs "Android SDK Command-line Tools (latest)" from Android Studio's SDK Manager → SDK Tools.

3. Clone this repository to a short location such as `C:\dev\sabera-hmi-lab` and switch to the working branch (for example `git switch main-cvuy1n`). Build outputs reach about 210 characters below the repository root, close to Windows' default 260-character path limit. `doctor.cmd` checks the location's length and the long-paths setting.

### One-time setup (phone)

1. Settings → About phone → tap "Build number" 7 times to enable Developer options.
2. Turn on "USB debugging" in Developer options.
3. Connect over USB and accept "Allow USB debugging?" on the phone ("Always allow from this computer" recommended).

Wireless (Android 11+, PC on the same Wi-Fi):

1. Developer options → turn on "Wireless debugging" → open "Pair device with pairing code".
2. On the PC run `adb pair <shown IP:port> <pairing code>` (first time only).
3. After that, pass the IP:port shown on the "Wireless debugging" screen (not the pairing one) to `-Connect`.

### Deploy

```powershell
tools\android\deploy.cmd 01                  # build → install → launch 01-machine-link
tools\android\deploy.cmd 01 -Pull            # git pull first (bring in changes made in the cloud)
tools\android\deploy.cmd 01 -Test            # also run unit tests first
tools\android\deploy.cmd 01 -Logcat          # show the app's log after launch (Ctrl+C to stop)
tools\android\deploy.cmd 01 -Connect 192.168.1.23:37155   # wireless
tools\android\deploy.cmd 01 -Device R5CT1234 # when several phones are connected
```

You can name the app by number (`01`), name (`machine-link`) or part of the name (`machine`). Ports listed in `deploy.properties` are forwarded from the phone to the PC with `adb reverse`. For apps that need a PC-side server (such as Machine Link), start the server on the PC first.

### From idea to device

1. Tell Claude Code (cloud or PC) the idea and have it implemented. In the cloud, the environment has the Android SDK, so it builds and tests before pushing to the working branch.
2. On the PC, run `tools\android\deploy.cmd <number> -Pull`.
3. Try it on the phone and tell Claude what you notice.

### Making a new app deployable

Add `NN-app-name/android/deploy.properties` (example: [01-machine-link/android/deploy.properties](../../01-machine-link/android/deploy.properties)).

```properties
# same value as app/build.gradle.kts
applicationId=dev.saberahmilab.example
# leave empty if not needed (comma-separated for several)
reversePorts=8701
```

### Notes

- The `.cmd` files run the `.ps1` scripts regardless of the PowerShell execution policy. The `.ps1` files are saved as UTF-8 with BOM so Windows PowerShell 5.1 reads the Japanese text correctly.
- If `JAVA_HOME` / `ANDROID_HOME` are unset, the tools look in Android Studio's default locations (bundled JDK, `%LOCALAPPDATA%\Android\Sdk`).
- Verification: the scripts were checked with PowerShell 7 on Linux against the real Android SDK and a fake `adb` that stands in for a phone. PSScriptAnalyzer 1.25.0's compatibility rules (Windows PowerShell 5.1 syntax, commands and types) report no violations. Running on Windows and installing on a real phone have not been verified yet.
