# アーキテクチャ

MASTER_SPEC 5章の共通アーキテクチャを、本リポジトリでどう実装したかを記録する。

## 全体像

```text
SABERA <-- BLE / SDK 1.2.1 --> Android アプリ (NN-*/android/app)
                                 |  GlassTransport (SdkGlassTransport | SimGlassTransport)
                                 |  HudScheduler -> CanvasPacketPlanner -> CanvasOp
                                 |  ドメイン reducer / ViewModel
                                 +-- BridgeClient (WebSocket, ループバック + adb reverse)
                                       |
                                 PC サーバー (NN-*/desktop/server, Node + TypeScript)
                                       |  BridgeServer（ペアリング・認証・seq・重複抑止・心拍）
                                       |  アプリ固有の権威ステート（固定刻み）
                                       +-- ブラウザ UI (Vite + Three.js)
```

## リポジトリ上の配置

| パス | 内容 |
| --- | --- |
| `shared/gradle/libs.versions.toml` | 全アプリ共通の Version Catalog（SDK/AGP/Kotlin の採用版を一元管理） |
| `shared/gradle/shared-modules.settings.gradle.kts` | 共有 Gradle モジュールを相対パスで include する settings スクリプト |
| `shared/sabera-core/android` | `GlassTransport`、`SdkGlassTransport`（SDK を呼ぶ唯一の場所）、HUD モデル、パケット計画、送信スケジューラ、入力イベント、計測・ログ |
| `shared/sabera-simulator/android` | `SimGlassTransport`（遅延/欠落/切断注入、仮想ジェスチャー/IMU、記録再生）、576×360 の Compose プレビュー |
| `shared/sensor-fusion/android` | IMU の単位・時刻処理、バイアス補正、リセンター、ヨードリフト監視、頭部ジェスチャー FSM、タップ FSM |
| `shared/communication/android` | v1 エンベロープ、JSON、`BridgeClient`（OkHttp WebSocket）、ペアリング、seq、重複抑止、心拍/stale 判定 |
| `shared/communication/ts` | 同じ v1 プロトコルの TypeScript 実装と `BridgeServer`、OSC/UDP（ローカル限定） |
| `shared/design-system/android` | グラス安全領域・HUD グリッド、Compose テーマ、状態表示コンポーネント |
| `shared/sabera-simulator/web` | ブラウザ用 576×360 HUD プレビュー（PC 側デモでグラス画面を再現） |

各アプリの `android/settings.gradle.kts` は Version Catalog と共有モジュールを相対パスで参照するので、他アプリをビルドせずに単独でビルドできる。PC 側はルートの npm workspaces で依存を一括管理し、各アプリは `npm run <script> -w NN-app/desktop` で個別に実行できる。

## 主要な設計判断

### SDK の隔離
SDK の API を呼ぶのは `SdkGlassTransport` のみ。アプリとシミュレーターは `GlassTransport` 経由で同じドメインロジックを動かす。モード（SIM / LIVE）は `GlassTransport.kind` で常に取得でき、HUD とスマホ画面に表示する。

### HUD 送信
- アプリは「表示したい最終状態」`HudScene`（テキスト id 0〜7、画像 id 0〜7）を投げるだけにする。
- `HudScheduler` は最新シーンだけを保持し（古いフレームは捨てる）、前回送信との差分を `CanvasPacketPlanner` で **1パケット190バイト以内** に分割して送る。画像は別レート制限で低頻度に送る。
- SDK は送信完了・表示完了を返さない。スケジューラは「SDK に渡した時刻」までしか記録せず、表示完了を名乗らない。
- 再接続後は最新シーンを全体再描画（`sendCanvas`）する。制御命令は再送しない。

### 文字サイズの扱い
SDK のキャンバスは文字サイズを指定できず、公式資料にも実寸の記載がない（未確認）。シミュレーターは `GlassFontProfile.ASSUMED`（推定値）で折り返しとはみ出しを判定し、画面に「推定フォント」と表示する。実機入手後に `tools/` の校正手順で実測値に置き換える。

### PC 連携の安全
- サーバーは既定で `127.0.0.1` にのみバインド。スマホは USB 接続で `adb reverse` を使う。
- 初回接続は6桁の一回限りペアリングコード（有効120秒）。成功するとセッショントークンを発行し、以後の再接続はトークンで行う。ブラウザ UI はサーバーが表示する URL のフラグメント（`#token=`）でトークンを受け取る。
- LAN 公開（WSS + 証明書ピン留め）は**未実装**。実装までは LAN モードを提供しない。
- 接続ごとに sessionId を発行、送信 seq は単調増加、命令は commandId で重複抑止、期待 revision と期限で検証する。古いセッションの命令は破棄する。

### 状態の権威
PC 側サーバーをゲーム状態・設備状態の唯一の権威とする（01/05/07 など）。Android は表示と要求だけを持ち、結果はサーバーの `*.result` と `*.state` で確定させる。
