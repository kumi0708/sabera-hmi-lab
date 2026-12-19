# Hidden World

[日本語](#日本語) | [English](#english)

## 日本語

![Hidden World — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**秘密情報を伝え合う2人用脱出ゲーム。** 探索担当はPCまたはスマホで装置を操作し、グラス担当は秘密のヒントを読む。声で協力しながら脱出する。

**使い方:** 探索担当が装置を調べる → グラス担当がヒントを読む → 声で伝え合い謎を解く。

**PCは任意です。** Android画面上部の「PC連携」「PCなし」で遊び方を選びます。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


### PCなしで遊ぶ（Android 1台＋SABERA、2人用）

1. アプリ上部の「PCなし」を選択。Bluetoothの権限を許可し、「グラスを選ぶ」か「前回のグラスに接続」を押します。別アプリがSABERAを使用中なら先にそちらで切断します。
2. 解析担当がSABERAを装着し、探索担当がスマホで「音声専用」か「タッチ専用」と、10分・8分・6分を選んで「ミッション開始」。PCサーバー、USB、ネットワーク、PCのペアリングコードは不要です。
3. タッチ専用では、配線でスマホの記号を伝え、返ってきた端子番号を押します。通路ではグラスの道順に従い隣のマスへ。受信では局名を伝え、3桁の周波数を入力して送信します。誤操作は10秒減点です。
4. 「停止」、アプリの背景移行、グラス切断で一時停止。接続を確認し、タッチ専用では「再開」を押し、音声専用では「再開」と発話します。モード間の進行引き継ぎやアプリ終了後の復元はありません。

スマホ用の操作盤と問題を使います。PC版の3D画面、練習、合図、ヒント消費、スコア集計はPC連携専用です。秘密はグラスにだけ表示します。

#### 音声で操作する

ミッション開始後に「SABERAマイク」をオンにし、Androidのマイク利用を許可します。Android 13以上で、外部音声入力と日本語の端末内認識に対応した音声認識サービスが必要です。SABERAからBluetoothで音声を受け取り、認識サービスの読み取りを確認すると「聞き取り中」と表示します。グラスの音声が届かない、または読み取りが確認できない場合は音声操作を停止します。「再開」か「スタート」で計時が始まります。「再会」「さいかい」も開始語として扱います。スマホに認識途中の文、直前の認識結果と判定理由が表示されます。発話が確定しない場合、開始語は0.5秒、その他のコマンドは1秒変化がなければ採用します。マイクをオフにすると表示履歴は消えます。回答は音声限定です。コースを変更するにはミッションを終了してください。

- 色配線は色に対応する「端子3」、帰還路は「左」「上」、扉の暗証番号は「コード523」のように発話します。
- スマホに候補が表示されたら、別の発話で12秒以内に「決定」と言います。「取り消し」で候補を消せます。
- 「停止」「再開」は即時に実行します。停止中も「再開」を聞き取るためマイクを使います。マイクを止めるにはスイッチをオフにしてください。アプリを背景に移すと音声操作はオフになります。

### PC連携で遊ぶ

グラスを装着したプレイヤーだけが秘密情報を見られる、2 人用の非対称協力ゲーム。舞台は故障した宇宙研究施設。PC の **Operator（探索担当）** は装置を操作できますが正しい手順を知らず、グラスの **Decoder（解析担当）** は暗号・安全な通路・周波数表を見られますが装置に触れません。声で情報を伝え合い、制限時間内に 3 つの装置を突破して脱出します。仕様は [SPEC.md](SPEC.md)。

> **状態: 開発中** — PC 側（権威サーバー・Operator 画面・開発用 Decoder 画面）と Android の Decoder アプリを実装し、ビルド・テスト・PC サーバーとの結合まで通っています（Linux で確認）。Pixel 6aにインストール済み。PCなしの実機通しプレイは未確認です。詳細は [docs/TEST_REPORT.md](docs/TEST_REPORT.md)。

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

**Escape game with private clues.** One player operates equipment on a PC or phone. The other reads private clues on SABERA. Talk to solve puzzles together.

**How it works:** Operator inspects device → Decoder reads clue → Discuss and solve.

**PC optional.** Choose PC mode (PC連携) or phone mode (PCなし) at the top of the Android app.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


### Phone mode (one Android phone, SABERA, two players)

1. Select PCなし, grant Nearby Devices access and choose グラスを選ぶ or reconnect with 前回のグラスに接続. Disconnect SABERA from any other app first.
2. The Decoder wears the glasses. The Operator selects 音声専用 (voice only) or タッチ専用 (touch only), chooses 10, 8 or 6 minutes and taps ミッション開始. No PC, USB, network or PC pairing code is needed.
3. In touch mode, read out symbols and tap the terminals named by the Decoder. Follow the directions on the glasses through the grid. Read out station names and submit three-digit frequencies. Each mistake costs ten seconds.
4. 停止, leaving the app or losing the glasses connection pauses the game. Reconnect and tap 再開 in touch mode or say 再開 in voice mode. Progress does not transfer between modes or survive process exit.

This mode has separate voice and touch puzzles and private clues on the glasses only. The 3D scene, tutorial, marks, consumable hints and scoring are exclusive to PC mode.

#### Voice controls

After starting a mission, enable SABERAマイク and grant microphone access. Requires Android 13 or newer and an on-device Japanese recognizer supporting external audio. The app streams the glasses microphone over Bluetooth. Wait for 聞き取り中 before speaking. If the stream stops or the recognizer does not consume the audio, voice control stops. Say 再開 or スタート to start the timer. The phone shows the current transcript, last result and decision. Stable interim commands are accepted after 0.5 seconds for start and 1 second for other commands. Turning off the microphone clears the transcript. Answers are voice only. End the mission to change courses.

- Match colors to terminals (端子3), follow the return path (左 for left, 上 for up), then unlock doors (コード523).
- Check the candidate on the phone. Say 決定 separately within 12 seconds to confirm or 取り消し to cancel.
- 停止 pauses and 再開 resumes immediately. The microphone stays active during a pause to hear 再開. Turn off the switch to stop listening. Backgrounding the app disables voice input.

### PC mode

A two-player asymmetric co-op game in which only the player wearing the glasses can see the secret information. The setting is a broken-down space research facility. The **Operator** on the PC can work the devices but does not know the correct procedure; the **Decoder** on the glasses can see codes, safe paths and frequency tables but cannot touch anything. Talk to each other, get through three devices before time runs out, and escape. See [SPEC.md](SPEC.md) (Japanese).

> **Status: In development** — The PC side (authoritative server, Operator screen, development Decoder screen) and the Android Decoder app are implemented, and they build, pass their tests and work against the PC server (verified on Linux). Installed on a Pixel 6a. A full phone-mode run with physical glasses remains unverified. See [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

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
