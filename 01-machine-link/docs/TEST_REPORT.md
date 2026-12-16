# Machine Link テスト結果

実施日: 2026-12-16。シミュレーターと実機の結果を区別して記録する。未実施の項目は PASS にしない。

## 実施環境

| 区分 | 環境 |
| --- | --- |
| PC 側 | Linux クラウド環境、Node.js、Chromium（Playwright） |
| Android ドメイン層 | Linux クラウド環境、OpenJDK 21。Android SDK が無いため、共有モジュールの純 Kotlin ソースとアプリの `domain/`・`control/` を検証用の JVM Gradle プロジェクト（リポジトリ外）でコンパイルして実行 |
| Android アプリ全体 | Linux クラウド環境、OpenJDK 21、Android SDK Platform 37.1 / Build Tools 37.0.0、Gradle Wrapper 9.8.0、AGP 9.4.0。Windows 開発機でのビルドは未実施 |
| 実機（SABERA） | **未実施** |

## 結果

| 対象 | 内容 | 結果 |
| --- | --- | --- |
| PC 側 | TypeScript 型チェック、vitest 28 件（サーバー・UI ロジック） | PASS |
| PC 監視画面 | 1920×1080 / 1366×768 / 1024 幅で表示崩れ・はみ出し・コンソールエラーなし（疑似操作端末とジャム注入あり） | PASS（ブラウザ確認） |
| Android 契約 | `MachineProtocolTest` 6 件。`desktop/server/protocol.ts` の設備 ID・状態・異常コード・操作・速度・拒否理由の文言と一致 | PASS（JVM） |
| Android reducer | `OperatorReducerTest` 12 件。PENDING→ACK→RUNNING、拒否、期限切れ、切断時に再送しない、選択の循環、操作可否、アーム残り秒、停止対象 | PASS（JVM） |
| グラス HUD | `MachineHudTest` 7 件。全状態×全操作結果×SIM/LIVE で、推定フォントでも 1 行・枠内・安全余白内・3 階層の帯内 | PASS（JVM、推定フォント） |
| 制御の結合 | `MachineControllerTest` 7 件。偽の PC と `SimGlassTransport`・`HudScheduler` を使い、ペアリング、グラスのタップ/長押し、HUD のグラス到達と PC へのミラー、グラス切断時の停止、再接続後に再送しない、終了時の制御解除 | PASS（JVM、シミュレーター） |
| Android ビルド | `:app:assembleDebug` で debug APK を作成。`:app:lintDebug` は指摘 0 件（初回の警告 5 件を修正） | PASS（Linux） |
| Android 単体テスト | `:app:testDebugUnitTest` 33 件（下記の各テストを Android の単体テストとして実行）。共有モジュール（sabera-core / communication / sensor-fusion / sabera-simulator）60 件 | PASS（Linux、Robolectric なし） |
| PC サーバーとの結合 | `PcServerIntegrationTest`。実際の PC サーバー（ループバック）に対し、速度→アーム→開始→停止を 20 回: 要求と最終状態の不一致 0。運転中の速度変更と未アームの開始は拒否 | PASS（JVM、ループバック） |

PC コマンド応答（JVM・ループバック、BLE 区間を含まない、n=85）: p50 1ms / p95 20ms / 最大 41ms。スマホ実機の値ではない。

## 未実施

- Windows 開発機でのビルド（Linux でのみ確認）
- 端末へのインストールと画面の動作確認（このクラウド環境は KVM が無くエミュレーターを起動できない）
- G4: スマホ上でのシミュレーターによる 90 秒デモの完走、30 分連続使用
- G5: 実機での接続・再接続各 5 回、HUD の可読性、入力の誤認識、表示遅延 p50/p95
- SPEC 6 章: 通信切断から仮想機器停止までの時間の PC での計測、PC 30 分負荷試験、端末の画面消灯/BT OFF での制御解除の実機確認
