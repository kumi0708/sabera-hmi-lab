# Hidden World

[日本語](#日本語) | [English](#english)

## 日本語

![Hidden World — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**秘密情報を伝え合う2人用脱出ゲーム。** PC担当は装置を操作し、グラス担当は秘密のヒントを読む。声で協力しながら脱出する。

**使い方:** PC担当が装置を調べる → グラス担当がヒントを読む → 声で伝え合い謎を解く。

**PC:** 必須（Operator画面・ゲーム進行）。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


グラスを装着したプレイヤーだけが秘密情報を見られる、2 人用の非対称協力ゲーム。舞台は故障した宇宙研究施設。PC の **Operator（探索担当）** は装置を操作できますが正しい手順を知らず、グラスの **Decoder（解析担当）** は暗号・安全な通路・周波数表を見られますが装置に触れません。声で情報を伝え合い、制限時間内に 3 つの装置を突破して脱出します。仕様は [SPEC.md](SPEC.md)。

> **状態: 開発中** — PC 側（権威サーバー・Operator 画面・開発用 Decoder 画面）と Android の Decoder アプリを実装し、ビルド・テスト・PC サーバーとの結合まで通っています（Linux で確認）。**端末へのインストールと実機（SABERA）での確認はまだです**。詳細は [docs/TEST_REPORT.md](docs/TEST_REPORT.md)。

### 構成

| 部分 | 場所 | 役割 |
| --- | --- | --- |
| PC サーバー | `desktop/server/` | ゲーム状態の唯一の権威。問題の生成と解の検証、時間・誤操作・ヒント・役割の管理。秘密は Decoder 役にだけ送る |
| Operator 画面 | `desktop/src/main.ts` | Three.js の低ポリ研究施設、操作盤、効果音、結果画面。観客に見せてよい（秘密を含まない） |
| 開発用 Decoder 画面 | `desktop/decoder.html` | 1 人で進行を確かめる開発モード（`npm run solo`）専用。秘密を表示する |
| Android Decoder | `android/app/` | グラスに秘密の HUD を表示。グラスのタップでページ切替、長押しで合図。スマホで目標つきの合図とヒント |

### 遊び方

1. PC で `npm start` を実行し、表示された Operator 画面をブラウザで開く。
2. Decoder がスマホのアプリでペアリングコード（Operator 画面に表示）を入力し、グラスをつなぐ。
3. Operator が難易度を選んで開始。練習（任意）のあと 3 ステージ。

| ステージ | Operator（PC） | Decoder（グラス） |
| --- | --- | --- |
| 配線 | 盤番号と 4〜5 個の端子（記号）が見える | 盤番号ごとの正しい接続順（似た盤が並ぶ） |
| 通路 | 区画の地図と自分の位置・出口 | 危険区画の地図（PC には見えない） |
| 周波数 | ランプの点灯パターンとダイヤル | パターンごとの正しい帯域 |

誤操作は残り時間 −10 秒。時間切れでゲームオーバー。結果は残り時間・誤操作・ヒント数からランク（S/A/B/C）。どちらかの接続が切れると一時停止し、再接続後に 3 秒の秒読みで再開します。

### Decoder の操作

| 操作 | グラス | スマホ |
| --- | --- | --- |
| 次のページ | タップ | 「次」 |
| 前のページ | 2 回タップ | 「前」 |
| 合図 | 長押し（目標なし） | 目標（例: `C4`）つきで送れる |
| ヒント | — | 確認ダイアログのあと（本編はスコア −200） |

スマホの HUD プレビューは秘密を含むため既定で隠し、アプリを離れると自動で隠します。

### グラスの HUD（576×360、設計値）

- 上段: `STAGE 1/3 配線` と残り時間 `残 07:21`
- 中段（7 行）: 盤番号と接続順、全角記号の危険地図、ランプと帯域、開示されたヒント
- 下段: 結果・相手の進み具合、ページ番号 `P1/3` と操作案内

文字サイズは SDK で指定できず実寸は**未確認**です。推定フォント（実機より大きめ）で全行が枠内に収まるよう組み、全角記号の等幅表示も実機では未確認です。HUD は PC の開発用画面（TypeScript）と Android（Kotlin）で同じ規則で作り、共通のフィクスチャ（`desktop/test/fixtures/hud-cases.json`、88 ケース）で一致を確認しています。

### ビルドと実行（Windows）

前提: Node.js 22 以上、JDK 21、Android SDK（Platform 37）、USB デバッグを有効にした Android 12 以上のスマホ。

1. PC サーバーと Operator 画面を起動する。

   ```powershell
   cd 07-hidden-world\desktop
   npm install   # 初回のみ（リポジトリ直下で npm install してもよい）
   npm start
   ```

   表示された「Operator 画面」の URL をブラウザで開きます。

2. Android アプリをビルドしてインストールする。

   ```powershell
   cd 07-hidden-world\android
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb reverse tcp:8702 tcp:8702
   ```

   リポジトリ直下で `tools\android\deploy.cmd 07` を実行すると、ビルド・インストール・ポート転送・起動を 1 回で行えます（[配置ツール](../tools/android/README.md)）。

3. アプリの「接続」タブでペアリングコードを入力し、グラスの経路（使わない／シミュレーター／実機）を選びます。

1 人で確認する開発モード: `npm run solo` で起動すると、ブラウザの開発用 Decoder 画面（秘密を表示）を使えます。本編のプレイには使わないでください。

PC サーバーとの結合テスト（任意）: `npm start` で起動したまま、Operator 画面の URL の `#token=` 以降を渡して単体テストを実行します。テストが Operator と Decoder の両方を担当して練習から脱出まで遊びます（ブラウザの Operator 画面は閉じておく）。

```powershell
$env:HW_IT_PORT = "8702"; $env:HW_IT_TOKEN = "<token>"
.\gradlew.bat :app:testDebugUnitTest --tests "*PcServerIntegrationTest*"
```

環境変数が無いときこのテストはスキップされます。

### 未実装・未確認

- 実機（SABERA）での接続・HUD 表示・タッチ入力、全角記号の見え方
- 頭部入力によるページ選択補助（SPEC では任意）
- バックグラウンドでの通信維持（フォアグラウンドサービス）。プレイ中は画面を点けたままにする
- LAN 公開（wss と証明書検証）。現在は adb reverse によるループバック接続のみ

### 関連文書

- [個別仕様](SPEC.md) / [テスト結果](docs/TEST_REPORT.md)
- [マスター仕様](../MASTER_SPEC.md) / [開発進捗](../DEVELOPMENT_STATUS.md)

## English

![Hidden World — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Escape game with private clues.** The PC player operates equipment; the glasses player reads private clues. Talk to solve puzzles together.

**How it works:** Operator inspects device → Decoder reads clue → Discuss and solve.

**PC:** Required — Operator screen and game server.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


A two-player asymmetric co-op game in which only the player wearing the glasses can see the secret information. The setting is a broken-down space research facility. The **Operator** on the PC can work the devices but does not know the correct procedure; the **Decoder** on the glasses can see codes, safe paths and frequency tables but cannot touch anything. Talk to each other, get through three devices before time runs out, and escape. See [SPEC.md](SPEC.md) (Japanese).

> **Status: In development** — The PC side (authoritative server, Operator screen, development Decoder screen) and the Android Decoder app are implemented, and they build, pass their tests and work against the PC server (verified on Linux). **They have not been installed on a phone or verified on real SABERA hardware yet**. See [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

### Structure

| Part | Location | Role |
| --- | --- | --- |
| PC server | `desktop/server/` | Single source of truth for the game. Generates puzzles and verifies their solutions, manages time, mistakes, hints and roles. Sends secrets only to the Decoder role |
| Operator screen | `desktop/src/main.ts` | Three.js low-poly facility, control panels, sound effects, result screen. Safe to show to an audience (contains no secrets) |
| Development Decoder screen | `desktop/decoder.html` | Only for the single-person development mode (`npm run solo`). Shows the secrets |
| Android Decoder | `android/app/` | Shows the secret HUD on the glasses. Tap on the glasses to turn pages, hold to ping. Marks with a target and hints from the phone |

### How to play

1. Run `npm start` on the PC and open the Operator screen URL it prints.
2. The Decoder enters the pairing code (shown on the Operator screen) in the phone app and connects the glasses.
3. The Operator picks a difficulty and starts. An optional tutorial, then 3 stages.

| Stage | Operator (PC) | Decoder (glasses) |
| --- | --- | --- |
| Wiring | Panel ID and 4–5 terminals (symbols) | Correct connection order per panel ID (with look-alike panels) |
| Route | Grid map, own position and exit | Map of hazardous cells (hidden from the PC) |
| Frequency | Lamp pattern and dial | Correct band for each pattern |

Each mistake costs 10 seconds. Running out of time ends the game. The result ranks the run (S/A/B/C) from remaining time, mistakes and hints. If either side disconnects the game pauses, then resumes after a 3-second countdown once both are back.

### Decoder controls

| Action | Glasses | Phone |
| --- | --- | --- |
| Next page | Tap | "Next" |
| Previous page | Double tap | "Previous" |
| Ping | Hold (no target) | Can send with a target (e.g. `C4`) |
| Hint | — | After a confirmation dialog (−200 points in the main game) |

The phone's HUD preview contains secrets, so it is hidden by default and hides itself whenever the app leaves the foreground.

### Glasses HUD (576×360, design values)

- Top: `STAGE 1/3 配線` and remaining time `残 07:21`
- Middle (7 lines): panel IDs and orders, a hazard map in full-width symbols, lamps and bands, revealed hints
- Bottom: results and the partner's progress, page number `P1/3` and control guide

Text size cannot be set through the SDK and the real glyph size is **unverified**. The layout uses an estimated (larger than real) font so that every line fits its box; whether full-width symbols render at equal width on the glasses is also unverified. The HUD is built by the same rules in the PC development screen (TypeScript) and on Android (Kotlin), and a shared fixture (`desktop/test/fixtures/hud-cases.json`, 88 cases) checks that both produce identical output.

### Build and run (Windows)

Prerequisites: Node.js 22 or later, JDK 21, Android SDK (Platform 37), and an Android 12+ phone with USB debugging enabled.

1. Start the PC server and the Operator screen.

   ```powershell
   cd 07-hidden-world\desktop
   npm install   # first time only (running npm install at the repository root also works)
   npm start
   ```

   Open the printed "Operator 画面" URL in a browser.

2. Build and install the Android app.

   ```powershell
   cd 07-hidden-world\android
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb reverse tcp:8702 tcp:8702
   ```

   Running `tools\android\deploy.cmd 07` at the repository root builds, installs, forwards the port and launches the app in one step (see [deploy tools](../tools/android/README.md)).

3. On the app's "接続" (Connect) tab, enter the pairing code and choose the glasses path (none / simulator / real device).

Single-person development mode: start with `npm run solo` to use the development Decoder screen in the browser (it shows the secrets). Do not use it for real play.

Integration test against the PC server (optional): with the server started by `npm start`, pass the part of the Operator URL after `#token=` and run the unit tests. The test plays both the Operator and the Decoder from the tutorial to the escape (close the browser Operator screen first).

```powershell
$env:HW_IT_PORT = "8702"; $env:HW_IT_TOKEN = "<token>"
.\gradlew.bat :app:testDebugUnitTest --tests "*PcServerIntegrationTest*"
```

The test is skipped when these environment variables are not set.

### Not yet implemented or verified

- Connection, HUD display, touch input and full-width symbol rendering on real SABERA hardware
- Head-movement page selection aid (optional in the SPEC)
- Keeping the connection alive in the background (foreground service). Keep the screen on while playing
- LAN exposure (wss with certificate validation). Currently loopback only, via adb reverse

### Related documents

- [App specification](SPEC.md) / [Test report](docs/TEST_REPORT.md)
- [Master specification](../MASTER_SPEC.md) / [Development status](../DEVELOPMENT_STATUS.md)
