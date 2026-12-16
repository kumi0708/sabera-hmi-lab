# SABERA HMI LAB — マスター開発仕様書

- 版: 2.0 / 2026-12-16
- 対象: Windows で開発する Android + SABERA 向け独立アプリ10本
- 状態: 設計仕様（実装・実機検証は未実施）
- 旧 CYBER VISION 等の企画は本書の新10企画で置き換える。

## 1. 目的

ゲーム、車載HMI、センサー統合、リアルタイム描画、外部機器制御、都市データ、AI開発を組み合わせ、装着型の人間機械インターフェースを研究・実装する。通知表示だけで終わる企画は禁止。各作品は独立した利用価値、明確な操作ループ、比較可能な検証結果を持つ。既存の業務資産や機密コードは流用せず、新規の公開可能な実装とする。

## 2. リポジトリと開発単位

```text
sabera-hmi-lab/
  README.md                   # 既存ファイルを維持し必要時に追記
  AGENTS.md                   # 既存ルールを維持
  CLAUDE.md                   # 既存ルールを維持
  MASTER_SPEC.md              # 本書
  DEVELOPMENT_STATUS.md       # 既存進捗を保持し更新
  01-machine-link/SPEC.md
  02-gesture-studio/SPEC.md
  03-twin-operator/SPEC.md
  04-agent-commander/SPEC.md
  05-projection-director/SPEC.md
  06-urban-explorer/SPEC.md
  07-hidden-world/SPEC.md
  08-vj-conductor/SPEC.md
  09-signal-vision/SPEC.md
  10-sensor-fusion-lab/SPEC.md
  shared/sabera-core/
  shared/sabera-simulator/
  shared/sensor-fusion/
  shared/communication/
  shared/design-system/
  tools/
  docs/
```

各アプリ配下に `android/`（独自 Gradle Wrapper、settings、app）、必要な場合のみ `desktop/`、`assets/`、`tests/`、`docs/`、`README.md`、`DEVELOPMENT_STATUS.md` を用意。Android applicationId は `dev.saberahmilab.<ハイフンなしのアプリ識別子>` とする。共有ライブラリは相対パスで参照し、他のアプリのビルドを要求しない。リポジトリ全体を clone すれば個別ビルドできること。入れ子の Git リポジトリは禁止。既存構造が異なる場合は勝手に削除せず、変更案を記録する。

## 3. 環境・技術選択

- Windows 11を主対象、macOSは準備・ビルド補助。PowerShell で `android/gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`、macOSでは `./gradlew`。実際のタスク名は構成に合わせる。
- Android Studio / SDK Platform 37 / Platform Tools / Command-line Tools / SDKに対応する JDK・AGP・Kotlin・Gradle の組み合わせ。公式サンプルの成功したバージョンを基準に固定。minSdk は取得した SDK の manifest 等から確認し、使用端末で検証。compileSdk と端末 OS を混同しない。
- Android は Kotlin、Jetpack Compose、Coroutines/Flow、ViewModel、Repository、DataStore。セッション記録は必要に応じて Room または JSONL。DI は手動でも可、テスト可能性優先。
- PC側は企画別に TypeScript + Vite + Three.js / WebGL2、Python、または Unity。既存 Unity 資産がなくても成立するブラウザベースのデモを優先する（Unity連携はアダプター）。Python依存は固定。Node/Pythonは採用先のみ必須。
- 無料・ローカルファースト。必須機能に有料APIやクラウドを要求しない。秘密情報、署名鍵、local.properties、生成キャッシュ、個人ログはコミットしない。

## 4. SABERA実機仕様とSDK確認

参照日 2026-12-16。公式 Getting Started の例では Maven `https://sdk.sabera.glass/maven`、`jp.jig.sabera.app.sdk:sabera-app-core:1.2.1`、compileSdk 37以上。実際に依存解決・ビルドして採用版を `docs/sdk/SDK_MATRIX.md` に記録する。

公式資料: 右目単眼 640×480、自由配置キャンバス576×360、BLE 5.3、6軸IMU、タップ/ダブルタップ/長押し、マイク PCM16/16kHzモノラル、カメラ・スピーカーなし。絶対方位、6DoF位置追跡、視線追跡、SLAM、物体認識、空間アンカーをグラス単体で実現できると仮定しない。頭部姿勢は相対推定で、ヨードリフトがある。

公開APIの入口: `getGlassManager`、`connectedDevice`、`showAutomaticSelectionDialog`、`createCommandManager`、`gestureEvents`、`imuData`、`startImuData` / `stopImuData`、`sendCanvas`、`sendCanvasElements`、`sendCanvasImage`、`removeCanvasImage`、`clearCanvas`、`closeCanvas`、`startCanvasAnimation` / `sendCanvasAnimationFrame` / `stopCanvasAnimation`。正確な型・パラメータ・対応FWは採用版の資料/サンプルで検証すること。SDK利用規約、Android権限・CompanionDeviceService、Activityコールバック解除、公式アプリとの切り替え手順も確認する。未確認APIを生成しない。

キャンバス更新はテキストID差分を基本とし、画像は小さく、低頻度。動画と静止画像のバッファ競合およびナビとの排他を考慮。SDK内部キューの滞留を避けるため、アプリ側で coalescing / backpressure を行い、古い描画フレームを送らない。SDKが送信完了を公開しない場合は実測から保守的な送信間隔を設定し、ACKや表示完了を捏造しない。開始時にファームウェア対応表を確認する。

公式参照:
- https://sdk.sabera.glass/
- https://sdk.sabera.glass/getting-started.html
- https://sdk.sabera.glass/pages/canvas.html
- https://sdk.sabera.glass/api/
- https://sdk.sabera.glass/bluetooth-commands.html
- https://github.com/jig-SABERA/sabera-sdk-samples
- イベント: https://vrtokyo.connpass.com/event/413668/ （今回の取得ではアクセス制限。事前制作・持込ルールを主催者に確認）

## 5. 共通アーキテクチャ

```text
SABERA <-- BLE / official SDK --> Android application
                                     | domain / state reducer
                                     | HUD scene + scheduler
                                     | simulator / recorded input
                                     +-- authenticated LAN bridge --> PC companion
                                                                  --> optional devices
```

- `sabera-core`: SDKアダプター、接続状態、ライフサイクル、権限、イベント、描画スケジューラ。アプリ側インターフェース名の例 `GlassTransport`, `HudScene`, `InputEvent` は独自設計であり公式SDK名ではない。
- `sabera-simulator`: 576×360プレビュー、輝度量子化近似、クリック入力、仮想姿勢、記録再生、BLE遅延/欠落/切断注入。モックと実機で同じドメインロジックを実行する。モードは画面とログに明示。シミュレータの応答時間を実機の結果と呼ばない。
- `sensor-fusion`: 単位と座標系の変換、時刻、バイアス補正、姿勢推定、ジェスチャーFSM、リセンター。raw値と補正値を区別。センサー欠落時は無効状態を返す。
- `communication`: ペアリング、認証、イベント型、シーケンス、期限、再接続、重複抑止、テスト用トランスポート。PC側サーバーを既定でループバックにバインドし、明示許可した場合だけLAN公開。ペアリングコードを短時間・一回限りで使い、認証済みWSS等を使用。証明書検証を無効化しない。ローカルデモは安全なUSB/adb reverse等も可。UDP/OSCは認証付きブリッジ内のローカル経路に限定する。
- `design-system`: グラスの安全領域、余白、文字サイズ候補、状態表現、Compose共通コンポーネント。アプリ独自の色調、タイポグラフィ、モーションは禁止しない。グラスの色に依存せず文字/形で区別する。

### 5.1 接続状態と入力

`Disconnected -> Connecting -> Ready -> Active -> Degraded -> Disconnected`。権限拒否/BT OFF/他アプリ接続中/互換性なしは原因別に表示。モック切替はユーザーが明示的に行う。再接続後は最新状態のみ再描画し、制御命令を再送しない。終了時は必要なストリームを停止し画面を閉じる。制御系のアーム状態は解除する。

タップ＝選択、ダブルタップ＝戻る候補、長押し＝明示確認または停止（アプリ別）。実SDKがOS/機器側と競合する操作は検証し、代替をスマホに用意する。ダブルタップとシングルの競合、チャタリング、連続認識をテスト。重大操作は頭部ジェスチャーだけで起動させない。

### 5.2 PCメッセージ仕様（プロジェクト内で定義する v1）

```json
{"v":1,"sessionId":"demo-session","seq":42,"id":"unique-event-id","type":"state.snapshot","source":"desktop","sentAtMs":0,"payload":{}}
```

`hello`, `heartbeat`, `state.snapshot`, `command.request`, `command.result`, `error` を共通型とする。アプリ別ペイロードは JSON Schema または Kotlin/TS の型 + バリデータで定義。接続ごとに sessionId、単調増加 seq、制御命令は commandId、期待リビジョン、期限を持たせる。状態と要求/受理/実行結果を分離。TCP/WSSでも古いセッションの命令は破棄し、命令再試行は明示的な冪等性が確認できる場合のみ。ハートビート1秒、3秒無通信で stale を初期値とし、アプリ安全要件が短い場合はそちら優先。異なる端末の単調時刻は直接比較しない。

## 6. HUDとスマホの品質

- 座標は左上原点の576×360論理領域。余白16px以上を設計上の初期値とし、実機で調整。見出し、主情報、状態/操作案内の3階層。日本語の可読性と文字幅を検証する。図中座標は設計値でSDKが保証する文字サイズではない。
- PC/スマホは滑らかなローカル描画を目標にするが、グラスに60fpsを要求しない。HUDはイベント駆動と差分更新。初期目標は数値2–5Hz、アクション系は小領域を実測に合わせる。緊急停止などの制御は描画キューに依存しない。
- 遅延が大きい場合は更新頻度、画像面積、情報優先度を調整。視認性、操作性、作品の核を削って完成扱いしない。改善が必要なものは BLOCKED と記録する。
- スマホに接続、権限、プレビュー、設定、ログ、終了手段を設ける。PCは状態変化が視認できるデモ画面を作る。文言、アイコン、アニメーション、空状態、エラー、復帰、アクセシビリティを完成させる。公道歩行中/運転中の没入操作は禁止。

## 7. 品質ゲート（全アプリ共通）

| Gate | 合格条件 |
|---|---|
| G0 環境 | Windowsで公式サンプル依存解決・ビルド、採用版とFW条件を記録 |
| G1 設計 | 個別仕様の機能・画面・状態遷移・通信契約・安全要件を確認 |
| G2 実装 | Android APK、必要なPC連携、個別README、実際に動く機能、デモデータ明示 |
| G3 テスト | 単体・契約・結合・UIテスト合格。正常/拒否/切断/復帰/不正入力を網羅 |
| G4 シミュレータ | 個別デモを完走、遅延/切断注入、30分連続使用でクラッシュなし、HUDのクリッピングなし |
| G5 実機 | 実機とFW、端末、ログ、表示写真/動画（同意取得）で検証。接続・再接続各5回、30分実行、画面可読性、入力誤認識、遅延 p50/p95 と欠落率を記録 |
| G6 公開 | 既知の制約・セットアップ・ライセンス・データ出典・再現手順・スクリーンショットを整備 |

数値は設計上の目標であり実機測定値ではない。PCの目標60fps（測定端末明示）、スマホUI応答100ms以内、PCコマンド応答p95 200ms以内（同一LAN、BLE除外）を基準とする。BLE入力から表示反映までのp95は実測し、個別用途の許容値と比較。未達は原因と対策、再計測結果を記録。表示完了の観測が困難なら外部カメラなどの測定手段を明記。G4のみは SIM_VERIFIED、G5合格で HARDWARE_VERIFIED、G6まで合格で RELEASE_READY とする。未実施項目は PASS にしない。

## 8. 実装順序と運用

1. 既存リポジトリを確認、G0、共通の接続/HUD/シミュレータ/通信契約を縦切りで完成。
2. 01 Machine Link → 07 Hidden World → 05 Projection Director を優先。各作品のG4までを先に通す。実機を得たらG5を優先し、必要な設計修正を共有基盤に反映。
3. 02 Gesture Studio → 10 Sensor Fusion Lab → 03 Twin Operator → 08 VJ Conductor → 04 Agent Commander → 06 Urban Explorer → 09 Signal Vision。共有処理は既存アプリで再利用可能な形に拡張。
4. 独立ブランチまたは worktree で並行作業可。ただし shared のAPI変更は契約テストとレビューを必須とし、全アプリを再ビルド。未コミットのユーザー変更を消さない。
5. 各アプリの `DEVELOPMENT_STATUS.md` に実行コマンド、成功/失敗、未解決、次のタスク、実機状況を記録。アプリごとに原子的なコミット。ユーザー指示なしに公開範囲変更・Push・リリース・外部機器起動をしない。
6. ハッカソンでは実機デモを優先するが、全10本を短時間で完成したと見せかけない。事前制作コード持込可否は未確認。公式規則に従う。

## 9. Claude Code / Codex への作業命令

本書と対象アプリの SPEC.md、既存 AGENTS.md / CLAUDE.md を読み、まず現状調査と差分計画を行う。実装→ビルド→テスト→操作確認→修正を反復。架空のSDK API、ダミーボタン、固定値を実測と表示すること、テストの無効化、未実施の完了報告は禁止。必要な外部サービス・権限・ハードウェアがない場合は、安全なシミュレータで検証できるところまで実装し、実データの接続状態とは区別する。成果報告は日本語、READMEは日本語を先頭に英語を併記。公開時は公式推奨の GitHub topic `sabera` を追加し、第三者素材・SDK規約を確認する。
