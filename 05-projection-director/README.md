# Projection Director

[日本語](#日本語) | [English](#english)

## 日本語

![Projection Director — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**投影面を見ながら四隅を調整。** プロジェクターの映像の歪みを現場で調整する。PC画面でもプレビューできる。

**使い方:** PCから映像を出力 → 調整する頂点を選択 → 歪みを補正しプレビュー。

**PC:** 必須（映像出力・変形処理）。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


プロジェクターの投影を、グラスを掛けたまま現場で合わせ込むための調整ツール。PC が投影ウィンドウに映像を出し、四隅の位置（コーナーピン）を射影変換で補正します。調整担当はスマホとグラスで頂点を選び、1px 単位や頭の向きで動かし、暗転・編集ロック・プリセットを扱います。仕様は [SPEC.md](SPEC.md)。

> **状態: 開発中** — PC 側（権威サーバー・投影ウィンドウ・操作パネル）と Android の調整アプリを実装し、ビルド・テスト・PC サーバーとの結合まで通っています（Linux で確認）。**端末へのインストール、実機（SABERA）での確認、実際のプロジェクターでの確認はまだです**。詳細は [docs/TEST_REPORT.md](docs/TEST_REPORT.md)、見せ方は [docs/DEMO.md](docs/DEMO.md)。

### 構成

| 部分 | 場所 | 役割 |
| --- | --- | --- |
| PC サーバー | `desktop/server/` | 投影状態の唯一の権威。四角形の検証（凹み・交差・小さすぎ・特異・NaN を拒否して直前の形を保つ）、リビジョン、取り消し履歴、解像度別プリセットの保存 |
| 投影ウィンドウ | `desktop/projector.html` | Three.js。シーンを出力解像度で描き、射影変換の逆写像でワープして出す。テスト格子・色バー・映像・物理演算。暗転は 0.4 秒のフェード |
| 操作パネル | `desktop/index.html` | ワープ済みプレビュー（頂点をドラッグ）、矢印キー・D パッド、映像パラメータ、プリセット（保存・適用・削除・JSON 書き出し/読み込み）、出力解像度、2 画面目への投影ウィンドウ表示 |
| Android 調整アプリ | `android/app/` | グラスに四角形の略図・選択頂点・X/Y・増分を表示。グラスのタップ・ダブルタップ・長押しと頭の向きで調整。スマホで全操作 |

### 調整の操作

| 操作 | グラス | スマホ | 操作パネル（PC） |
| --- | --- | --- | --- |
| 次の頂点 | タップ | 頂点ボタン・略図をタップ | 1〜4 キー・ハンドルをクリック |
| 粗/細の切替 | ダブルタップ | 「粗」「細」 | 増分ボタン |
| 頂点を動かす | 長押しで「頭で移動」を開始、もう一度で確定 | D パッド（押しっぱなしで連続） | 矢印キー（Shift で 1px）・ドラッグ |
| 取り消し/やり直し | — | 「戻す」「やり直す」 | Ctrl+Z / Ctrl+Y |
| 暗転・編集ロック | — | 「暗転」「編集ロック」 | B / L キー |

- 増分は粗 8px・細 1px（1920 幅基準。粗は出力解像度に比例し、4K で 16px、720p で 5px）。
- 頭で移動: 開始時の向きが基準。4° のデッドゾーン、1° あたり 6px/s、最大 120px/s（1920 幅基準）、PC への送信は 100ms 以上の間隔。センサー途絶・PC 切断・ロック・60 秒経過で自動で止まります。ヨー・ピッチの向きは実機で**未確認**のため、スマホで左右・上下を反転できます。
- 連続した調整は PC で 1 件の履歴にまとめます（同じ頂点・0.8 秒以内）。
- PC と切断すると調整は止まります（投影は最後の状態のまま）。暗転は操作パネルと投影ウィンドウ（B キー、この画面だけ）でいつでもできます。

### グラスの HUD（576×360、設計値）

- 上段: `PROJECTOR  EDIT  PC:OK`（ロック中は `LOCK`、暗転中は `暗転`）
- 中央左: 四角形の略図（240×150 のグレースケール画像。出力の枠は点線、選択頂点は白い四角。座標の文字は入れない）
- 中央右: `頂点 2 右上` / `X 1913  Y 6` / `増分 粗 8px` / 状態（拒否理由の最初の一文など）
- 下段: `タップ:次の頂点 ダブル:粗/細 長押し:頭で移動`

略図の画像は HUD 送信の都合で最短 1 秒ごとに更新され、X/Y の文字より遅れて追従します。文字サイズは SDK で指定できず実寸は**未確認**です。

### ビルドと実行（Windows）

前提: Node.js 22 以上、JDK 21、Android SDK（Platform 37）、USB デバッグを有効にした Android 12 以上のスマホ。投影には 2 画面目（プロジェクター）があると便利です。

1. PC サーバーを起動する。

   ```powershell
   cd 05-projection-director\desktop
   npm install   # 初回のみ（リポジトリ直下で npm install してもよい）
   npm start
   ```

   表示された「操作パネル」の URL をブラウザで開き、「投影ウィンドウを開く」を押します。Chrome / Edge で画面の配置を許可すると 2 画面目に開きます。投影ウィンドウをクリックして F キーで全画面にします。プリセットは `desktop/data/presets.json` に保存されます（Git には含めません）。

2. Android アプリをビルドしてインストールする。

   ```powershell
   cd 05-projection-director\android
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb reverse tcp:8703 tcp:8703
   ```

   リポジトリ直下で `tools\android\deploy.cmd 05` を実行すると、ビルド・インストール・ポート転送・起動を 1 回で行えます（[配置ツール](../tools/android/README.md)）。

3. アプリの「接続」タブで、操作パネル右上のペアリングコード（120 秒有効・一回限り）を入力し、グラスの経路（使わない／シミュレーター／実機）を選びます。

PC サーバーとの結合テスト（任意）: 一時的なプリセットファイルでサーバーを起動し、操作パネルの URL の `#token=` 以降を渡して単体テストを実行します（テストが頂点・解像度・ロックを書き換えるため）。

```powershell
$env:PROJECTION_DIRECTOR_PRESETS = "$env:TEMP\pd-it.json"; npm start   # desktop で
$env:PD_IT_PORT = "8703"; $env:PD_IT_TOKEN = "<token>"
.\gradlew.bat :app:testDebugUnitTest --tests "*PcServerIntegrationTest*"   # android で
```

環境変数が無いときこのテストはスキップされます。

### 未実装・未確認

- 実機（SABERA）での接続・HUD 表示・タッチ入力・頭の向きの符号
- 実際のプロジェクターでの投影、2 画面目への自動配置（Window Management API はブラウザの許可が必要）
- 動画ファイルの再生（SPEC の「動画」は、明滅しない手続き生成の映像シーンで代替）
- 投影ウィンドウの画素数と出力解像度が違う場合の自動調整（操作パネルで警告のみ）
- バックグラウンドでの通信維持（フォアグラウンドサービス）。調整中は画面を点けたままにする

### 関連文書

- [個別仕様](SPEC.md) / [テスト結果](docs/TEST_REPORT.md) / [デモ手順](docs/DEMO.md)
- [マスター仕様](../MASTER_SPEC.md) / [開発進捗](../DEVELOPMENT_STATUS.md)

## English

![Projection Director — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Align a projection while viewing it.** Adjust the four corners of a projected image; preview on the PC without a projector.

**How it works:** Output test image → Select a corner → Adjust and preview.

**PC:** Required — output and image transformation.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


A calibration tool for aligning a projector on site while wearing the glasses. The PC shows the picture in a projector window and corrects the four corners (corner-pin) with a homography. The operator picks a corner on the phone or glasses, moves it in 1px steps or with head movement, and handles blackout, edit lock and presets. See [SPEC.md](SPEC.md) (Japanese).

> **Status: In development** — The PC side (authoritative server, projector window, control panel) and the Android director app are implemented, and they build, pass their tests and work against the PC server (verified on Linux). **They have not been installed on a phone, verified on real SABERA hardware, or tried with a real projector yet**. See [docs/TEST_REPORT.md](docs/TEST_REPORT.md) and, for how to show it, [docs/DEMO.md](docs/DEMO.md).

### Structure

| Part | Location | Role |
| --- | --- | --- |
| PC server | `desktop/server/` | Single source of truth for the projection. Validates the quad (rejects concave, self-intersecting, too small, singular or NaN shapes and keeps the previous one), revisions, undo history, presets per resolution |
| Projector window | `desktop/projector.html` | Three.js. Renders the scene at output resolution and warps it with the inverse homography. Test grid, colour bars, visual and physics scenes. Blackout fades over 0.4 s |
| Control panel | `desktop/index.html` | Warped preview (drag the corners), arrow keys and d-pad, scene parameters, presets (save, apply, delete, JSON export/import), output resolution, opening the projector window on a second screen |
| Android director app | `android/app/` | Shows a quad diagram, the selected corner, X/Y and the step on the glasses. Adjust with tap, double tap, hold and head movement on the glasses; every control is also on the phone |

### Controls

| Action | Glasses | Phone | Control panel (PC) |
| --- | --- | --- | --- |
| Next corner | Tap | Corner buttons or tap the diagram | Keys 1–4 or click a handle |
| Coarse/fine | Double tap | "粗" / "細" | Step buttons |
| Move the corner | Hold to start "move with head", hold again to confirm | D-pad (repeats while held) | Arrow keys (Shift for 1px), drag |
| Undo/redo | — | "戻す" / "やり直す" | Ctrl+Z / Ctrl+Y |
| Blackout, edit lock | — | "暗転" / "編集ロック" | B / L keys |

- Steps are coarse 8px and fine 1px (for a 1920-wide output; coarse scales with the output resolution: 16px at 4K, 5px at 720p).
- Move with head: the direction at the start is the reference. 4° dead zone, 6px/s per degree, at most 120px/s (for 1920 wide), sends to the PC at most every 100 ms. It stops by itself when the sensor drops out, the PC disconnects, the output is locked, or after 60 seconds. The yaw/pitch directions on real hardware are **unverified**, so the phone lets you invert horizontal and vertical.
- Consecutive adjustments are merged into one history entry on the PC (same corner, within 0.8 s).
- If the PC disconnects, adjustment stops (the projection keeps its last state). Blackout is always available from the control panel and the projector window (B key, that window only).

### Glasses HUD (576×360, design values)

- Top: `PROJECTOR  EDIT  PC:OK` (`LOCK` when locked, `暗転` during blackout)
- Centre left: a quad diagram (a 240×150 grayscale image; dashed output frame, white square on the selected corner, no coordinate labels)
- Centre right: `頂点 2 右上` / `X 1913  Y 6` / `増分 粗 8px` / status (such as the first sentence of a reject reason)
- Bottom: `タップ:次の頂点 ダブル:粗/細 長押し:頭で移動`

Because of how HUD images are sent, the diagram updates at most once per second and lags behind the X/Y text. Text size cannot be set through the SDK and the real glyph size is **unverified**.

### Build and run (Windows)

Requirements: Node.js 22 or later, JDK 21, Android SDK (Platform 37), an Android 12 or later phone with USB debugging enabled. A second screen (the projector) is useful for the projection.

1. Start the PC server.

   ```powershell
   cd 05-projection-director\desktop
   npm install   # first time only (or run npm install at the repository root)
   npm start
   ```

   Open the "control panel" URL it prints and press "投影ウィンドウを開く" (open projector window). In Chrome or Edge, allowing window placement opens it on the second screen. Click the projector window and press F for full screen. Presets are saved to `desktop/data/presets.json` (not committed to Git).

2. Build and install the Android app.

   ```powershell
   cd 05-projection-director\android
   .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   adb reverse tcp:8703 tcp:8703
   ```

   Running `tools\android\deploy.cmd 05` at the repository root builds, installs, forwards the port and launches the app in one step (see the [deploy tools](../tools/android/README.md)).

3. In the app's "接続" (Connect) tab, enter the pairing code from the top right of the control panel (valid for 120 seconds, single use) and choose the glasses route (none / simulator / real device).

Integration test against the PC server (optional): start the server with a temporary preset file, then run the unit tests with the part of the control panel URL after `#token=` (the test changes the corners, resolution and lock).

```powershell
$env:PROJECTION_DIRECTOR_PRESETS = "$env:TEMP\pd-it.json"; npm start   # in desktop
$env:PD_IT_PORT = "8703"; $env:PD_IT_TOKEN = "<token>"
.\gradlew.bat :app:testDebugUnitTest --tests "*PcServerIntegrationTest*"   # in android
```

Without the environment variables this test is skipped.

### Not yet implemented or verified

- Connection, HUD display, touch input and head-direction signs on real SABERA hardware
- Projection through a real projector, and automatic placement on the second screen (the Window Management API needs browser permission)
- Playing video files (the "video" in the SPEC is replaced by a procedurally generated visual scene with no flashing)
- Automatic handling when the projector window's pixel size differs from the output resolution (the control panel only warns)
- Keeping the connection alive in the background (foreground service). Keep the screen on while adjusting

### Related documents

- [Specification](SPEC.md) (Japanese) / [Test report](docs/TEST_REPORT.md) / [Demo guide](docs/DEMO.md)
- [Master specification](../MASTER_SPEC.md) / [Development status](../DEVELOPMENT_STATUS.md)
