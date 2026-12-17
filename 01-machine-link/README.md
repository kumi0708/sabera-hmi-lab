# Machine Link

[日本語](#日本語) | [English](#english)

## 日本語

![Machine Link — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**仮想工場をグラスから監視・操作。** 工場の設備状態を手元の画面を見ずに確認する。

**使い方:** 仮想設備を選択 → スマホで安全確認・開始 → 稼働状態をHUDで確認。

**PC:** 必須（仮想設備の状態管理）。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


装着型の双方向機械 HMI。PC 上の仮想生産セル（搬送コンベア・回転台・検査ゲート）を、SABERA グラスとスマホから監視・操作します。手元の画面を見ずに対象と状態を確かめ、「要求した操作」と「実際に実行された結果」が一致したかをグラスで確認できることを目指します。仕様は [SPEC.md](SPEC.md)。

> **状態: 開発中** — PC 側は実装済み。Android 操作端末アプリは debug APK のビルド・単体テスト・lint まで通っています（Linux で確認）。**端末へのインストールと実機（SABERA）での確認はまだです**。詳細は [docs/TEST_REPORT.md](docs/TEST_REPORT.md)。

### 構成

| 部分 | 場所 | 役割 |
| --- | --- | --- |
| PC サーバー | `desktop/server/` | 設備状態の唯一の権威。60Hz 固定刻みの仮想セル、命令の検証、500ms ウォッチドッグ |
| PC 監視画面 | `desktop/src/` | Three.js の 3D セル、制御タイムライン（CSV 保存）、異常注入、グラス表示ミラー |
| Android 操作端末 | `android/app/` | スマホでアーム・速度・開始/停止・リセット。グラスに HUD を表示し、タッチで選択と停止 |

PC が唯一の権威です。端末は状態を推測で書き換えず、要求（PENDING）・受理（ACK）・実行確認（RUNNING の観測）を分けて表示します。

### 操作

| 操作 | どこで | 内容 |
| --- | --- | --- |
| 対象の選択 | グラス（タップで次、2回タップで前）／スマホ | 3 設備を循環 |
| 速度 | スマホ | 0/25/50/75/100%（停止中のみ） |
| アーム | スマホ | 30 秒有効。期限の判定は PC |
| 開始 | スマホ（1.2 秒長押し） | アーム中のみ。グラスからは開始できない |
| 停止 | グラス（長押し）／スマホ | 常に送れる |
| 復旧 | PC で原因を解消 → スマホでリセット → アームからやり直し | 自動では再開しない |

安全側の動作: グラスの切断、グラス経路の切替、画面消灯・バックグラウンド、アプリ終了では、稼働中とアーム中の設備に停止を送り、PC から切り離します。PC 側も操作端末の無通信 500ms で独立に停止します。命令は再送しません（切断時は結果不明として扱う）。**これは安全認証された非常停止ではありません。**

### グラスの HUD（576×360、設計値）

- 上段: `MACHINE LINK`、`SIM`/`LIVE` と PC 接続状態
- 中段: 対象（`1/3 CV-1 搬送コンベア`）、状態（`PENDING 開始要求中`、`FAULT JAM ジャム` など）、速度と横ゲージ、処理個数または異常の原因
- 下段: ACK・拒否理由、操作案内

文字サイズは SDK で指定できず実寸は**未確認**です。推定フォント（実機より大きめ）で全行が 1 行に収まるよう組み、テストで確認しています。

### ビルドと実行（Windows）

前提: Node.js 22 以上、JDK 21、Android SDK（Platform 37）、USB デバッグを有効にした Android 12 以上のスマホ。

1. PC サーバーと監視画面を起動する。

   ```powershell
   cd 01-machine-link\desktop
   npm install   # 初回のみ（リポジトリ直下で npm install してもよい）
   npm start
   ```

   表示された「監視画面」の URL をブラウザで開きます。ペアリングコードは監視画面とターミナルに出ます。

2. Android アプリをビルドしてインストールする。

   ```powershell
   cd 01-machine-link\android
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb reverse tcp:8701 tcp:8701
   ```

   リポジトリ直下で `tools\android\deploy.cmd 01` を実行すると、ビルド・インストール・ポート転送・起動を 1 回で行えます（[配置ツール](../tools/android/README.md)）。

3. アプリの「接続」タブでペアリングコードを入力し、グラスの経路（使わない／シミュレーター／実機）を選びます。

PC サーバーとの結合テスト（任意）: サーバーを起動したまま、表示されたペアリングコードを渡して単体テストを実行します。

```powershell
$env:ML_IT_PORT = "8701"; $env:ML_IT_CODE = "123456"
.\gradlew.bat :app:testDebugUnitTest --tests "*PcServerIntegrationTest*"
```

環境変数が無いときこのテストはスキップされます。

### 未実装・未確認

- 実機（SABERA）での接続・HUD 表示・タッチ入力（G5）
- 相対ヨーによる選択候補の移動（SPEC では任意）
- LAN 公開（wss と証明書検証）。現在は adb reverse によるループバック接続のみ
- 任意の ESP32 デモ機器アダプター

### 関連文書

- [個別仕様](SPEC.md) / [テスト結果](docs/TEST_REPORT.md)
- [マスター仕様](../MASTER_SPEC.md) / [開発進捗](../DEVELOPMENT_STATUS.md)

## English

![Machine Link — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Monitor and control a virtual factory.** Observe equipment without looking down at a screen.

**How it works:** Select equipment → Arm and start on phone → Check status on HUD.

**PC:** Required — authoritative virtual equipment state.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


A wearable, two-way machine HMI. You monitor and operate a virtual production cell on the PC (conveyor, turntable, inspection gate) from SABERA glasses and a phone. The goal is to confirm the target and its state without looking at a handheld screen, and to see on the glasses whether the requested operation matches what was actually executed. See [SPEC.md](SPEC.md) (Japanese).

> **Status: In development** — The PC side is implemented. The Android operator app builds as a debug APK and passes its unit tests and lint (verified on Linux), but **it has not been installed on a phone or verified on real SABERA hardware yet**. See [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

### Structure

| Part | Location | Role |
| --- | --- | --- |
| PC server | `desktop/server/` | Single source of truth for equipment state. 60 Hz fixed-step virtual cell, command validation, 500 ms watchdog |
| PC monitor | `desktop/src/` | Three.js 3D cell, control timeline (CSV export), fault injection, glasses display mirror |
| Android operator | `android/app/` | Arm, speed, start/stop and reset on the phone. Shows the HUD on the glasses; touch selects and stops |

The PC is the only authority. The phone never guesses state; it shows request (PENDING), acceptance (ACK) and execution (RUNNING observed) separately.

### Controls

| Action | Where | Notes |
| --- | --- | --- |
| Select target | Glasses (tap: next, double tap: previous) / phone | Cycles through the 3 machines |
| Speed | Phone | 0/25/50/75/100% (only while stopped) |
| Arm | Phone | Valid for 30 s. The PC decides expiry |
| Start | Phone (hold 1.2 s) | Only while armed. Cannot be started from the glasses |
| Stop | Glasses (hold) / phone | Always available |
| Recovery | Clear the cause on the PC → reset on the phone → arm again | Never restarts automatically |

Fail-safe behavior: when the glasses disconnect, the glasses path is switched, the screen turns off or the app goes to the background, or the app exits, the phone sends stop to running and armed machines and disconnects from the PC. The PC also stops everything on its own after 500 ms without operator traffic. Commands are never resent (after a disconnect their outcome is treated as unknown). **This is not a safety-certified emergency stop.**

### Glasses HUD (576×360, design values)

- Top: `MACHINE LINK`, `SIM`/`LIVE` and PC link state
- Middle: target (`1/3 CV-1 …`), state (`PENDING …`, `FAULT JAM …`, etc.), speed with a gauge, item count or fault cause
- Bottom: ACK / rejection reason, control hints

The SDK cannot set the font size and the real glyph size is **unverified**. Every line is laid out to fit on one line with an estimated (larger than real) font profile, and tests check this.

### Build and run (Windows)

Requirements: Node.js 22+, JDK 21, Android SDK (Platform 37), an Android 12+ phone with USB debugging enabled.

1. Start the PC server and monitor.

   ```powershell
   cd 01-machine-link\desktop
   npm install   # first time only (or run npm install at the repository root)
   npm start
   ```

   Open the printed monitor URL in a browser. The pairing code appears on the monitor and in the terminal.

2. Build and install the Android app.

   ```powershell
   cd 01-machine-link\android
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb reverse tcp:8701 tcp:8701
   ```

   From the repository root, `tools\android\deploy.cmd 01` builds, installs, forwards the port and launches in one step ([deploy tools](../tools/android/README.md)).

3. In the app's 接続 (Connect) tab, enter the pairing code and choose the glasses path (none / simulator / real device).

Optional integration test against the PC server: keep the server running and pass the printed pairing code to the unit tests.

```powershell
$env:ML_IT_PORT = "8701"; $env:ML_IT_CODE = "123456"
.\gradlew.bat :app:testDebugUnitTest --tests "*PcServerIntegrationTest*"
```

Without these variables the test is skipped.

### Not yet implemented or verified

- Connection, HUD display and touch input on real SABERA hardware (G5)
- Moving the selection with relative yaw (optional in the spec)
- LAN exposure (wss with certificate validation). Only loopback via adb reverse is supported now
- Optional ESP32 demo device adapter

### Related documents

- [App spec](SPEC.md) / [Test report](docs/TEST_REPORT.md)
- [Master spec](../MASTER_SPEC.md) / [Development status](../DEVELOPMENT_STATUS.md)
