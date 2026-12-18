# 開発進捗

最終更新: 2026-12-19

## 2026-12-19 Windowsでの検証

- 02・03・04・06・08・09・10でPC側の型エラーを解消。通信のアプリID、役割、メッセージ処理を修正し、Androidに初回ペアリングコード入力を追加した。
- 全10作品でPCの型チェック・ビルド成功。共通モジュールを含むPCテスト141件成功。Edgeのヘッドレス実行で10作品の画面からPCサーバーへの認証を確認した。
- Androidは全10作品のdebug APK生成に成功。Lintはエラー0件、警告19件。JVMテストはアプリ201件と共通60件が成功し、スキップ0件。01・05・07はローカルPCサーバーを使う結合テストを含む。
- Android 14 x86_64エミュレーターで全10作品のインストール・起動・ホーム復帰を確認。今回修正した7作品はコード入力からサーバー接続まで確認した。10の記録試験は合成データ50Hz・仮想30分、9万件の順序と姿勢推定の再現性を検証した。
- PCサーバー10作品で各2接続を1,800秒維持。01の仮想3設備は毎秒の確認で稼働を維持し、搬送594件、回転台592件、検査590件。試験プロセス全体のRSSは毎分の観測で58〜97MiB、終了時89MiB。Androidやブラウザーを30分連続操作した結果ではない。
- [Windows検証手順](docs/VERIFY_WINDOWS.md)と[デモ手順](DEMO_RUNBOOK.md)を参照。全画面の目視、全デモの通し操作、SABERAと実投影機の検証は未完了。G4・G5の合格判定は行っていない。

## 2026-12-18 WindowsでのPC側統合

- 01 Machine Link は操作端末の離脱時にHUDを閉じ、切断済み端末の遅延命令を破棄。端末の停止とPCの全停止を優先し、停止前の待機命令を取り消す。
- 05 Projection Director は四方向の移動を1px・8pxで検証。07 Hidden World は100 seedの連続クリアと進行中のseed非公開を検証し、HUDテストでCRLFとLFの差を吸収。
- 全10作品でPCビルド成功。npm.cmd test は共通モジュール込みで140件成功。型チェックは01・05・07で成功。変更対象外の02・03・04・06・08・09・10には既存の型エラーが残る。
- Androidはmainの実装を維持。別ブランチの簡易SIM版のエミュレーター結果は統合版には適用しない。SABERA実機は未検証。

## 現在のフェーズ

**フェーズ1: Android・PCの実装と検証** — Windows上でPCアプリとAndroidエミュレーターの起動・接続を検証しました。以下の2026-12-17時点の記録は当時のLinux検証結果です。

## 現在地（2026-12-17）

全 10 本の Android アプリと PC デスクトップアプリの実装が完了し、`main` ブランチへマージ済みです。

| 区分 | アプリ | 状態 |
| --- | --- | --- |
| 実装完了（10 本） | 01〜10 全本 | Android + PC デスクトップとも実装済み。Linux でビルド・単体テスト・lint 通過 |

まだ確認していないこと:

- スマホへのインストールと Android 画面の操作（クラウド環境に KVM が無く、エミュレーターを起動できない）
- SABERA 実機での接続・HUD の見え方・タッチ入力・IMU の向き
- Windows 開発機でのビルド（Linux でのみ確認）
- アプリ固有の機器（01 の ESP32、05 の実際のプロジェクター）

## 状態の定義

| 状態 | 意味 |
| --- | --- |
| 未着手 | 作業を始めていない |
| 仕様策定中 | 仕様や設計を検討している |
| 開発中 | 実装を進めている |
| 検証中 | 主要機能の実装を終え、動作と品質を確認している |
| 完成 | 単独でビルド、インストール、実行でき、実機での確認を終えている |
| 保留 | 作業を止めている（理由を備考に書く） |

## リポジトリの準備

- [x] フォルダ構成の作成
- [x] 各アプリのREADMEの作成（概要は仮）
- [x] AGENTS.md、CLAUDE.mdの作成
- [x] 開発進捗管理ファイルの作成
- [x] 正式なMASTER_SPEC.mdの配置（版2.0、設計仕様）
- [ ] 正式仕様に基づく各READMEの更新（各アプリの `SPEC.md` は作成済み）
- [x] 開発環境の構築とSDKの導入（SABERA SDK 1.2.1、Windows開発機）

## アプリ

| No. | アプリ | 状態 | 実機確認 | 備考 |
| --- | --- | --- | --- | --- |
| 01 | [Machine Link](01-machine-link/README.md) | 開発中 | 未 | PC側実装済み。Android操作端末アプリは debug APK のビルド・単体テスト33件・lint 0件まで通過（Linux）。PCサーバーとの結合で20回操作の不一致0。端末での動作確認と実機確認は未実施（[テスト結果](01-machine-link/docs/TEST_REPORT.md)） |
| 02 | [Gesture Studio](02-gesture-studio/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（BridgeServer・ジェスチャービジュアライザー）を実装。Android: ユニットテスト26件・assembleDebug・lint 0件（Linux）。PC: テスト2件・Vite ビルド通過。実機確認は未実施 |
| 03 | [Twin Operator](03-twin-operator/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（Three.js 3D ツインビュー・BridgeServer）を実装。Android: ユニットテスト16件・assembleDebug・lint 0件（Linux）。PC: テスト3件・Vite ビルド通過。実機確認は未実施 |
| 04 | [Agent Commander](04-agent-commander/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（BridgeServer・エージェントダッシュボード）を実装。Android: ユニットテスト17件・assembleDebug・lint 0件（Linux）。PC: テスト5件・Vite ビルド通過。実機確認は未実施 |
| 05 | [Projection Director](05-projection-director/README.md) | 開発中 | 未 | PC側（権威サーバー・射影変換・投影ウィンドウ・操作パネル）とAndroid調整アプリを実装。PC側テスト25件、Android単体テスト20件・lint 0件、PCサーバーとの結合で10回の調整とundo/redo再現・誤解像度プリセット拒否・切断中の不適用を確認（Linux）。端末・実機・プロジェクターでの確認は未実施（[テスト結果](05-projection-director/docs/TEST_REPORT.md)） |
| 06 | [Urban Explorer](06-urban-explorer/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（POI配信サーバー・マップコンソール）を実装。Android: ユニットテスト13件・assembleDebug・lint 0件（Linux）。PC: テスト3件・Vite ビルド通過。実機確認は未実施 |
| 07 | [Hidden World](07-hidden-world/README.md) | 開発中 | 未 | PC側（権威サーバー・Operator画面・開発用Decoder画面）とAndroid Decoderアプリを実装。PC側テスト30件、Android単体テスト18件・lint 0件、PCサーバーとの結合で練習→3ステージ→脱出（Linux）。端末での動作確認と実機確認は未実施（[テスト結果](07-hidden-world/docs/TEST_REPORT.md)） |
| 08 | [VJ Conductor](08-vj-conductor/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（BridgeServer・WebGLエフェクトステージ）を実装。Android: ユニットテスト20件・assembleDebug・lint 0件（Linux）。PC: テスト2件・Vite ビルド通過。実機確認は未実施 |
| 09 | [Signal Vision](09-signal-vision/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（3交差点シミュレーター・研究用モニター・フォルト注入）を実装。Android: ユニットテスト16件・assembleDebug・lint 0件（Linux）。PC: テスト5件・Vite ビルド通過。実機確認は未実施 |
| 10 | [Sensor Fusion Lab](10-sensor-fusion-lab/README.md) | 開発中 | 未 | ドメイン層・Android アプリ・PC デスクトップ（センサーシミュレーター・リアルタイムダッシュボード）を実装。Android: ユニットテスト15件・assembleDebug・lint 0件（Linux）。PC: テスト4件・Vite ビルド通過。実機確認は未実施 |

## 共通モジュール

| モジュール | 状態 | 備考 |
| --- | --- | --- |
| `shared/sabera-core` | 開発中 | 単体テスト合格（開発機）。実機未確認 |
| `shared/sabera-simulator` | 開発中 | Kotlin版（SimGlassTransport）とWeb版HUDプレビュー。Web版のテスト合格 |
| `shared/sensor-fusion` | 開発中 | 単体テスト合格（開発機）。実機のIMUでは未確認 |
| `shared/communication` | 開発中 | Kotlin版とTypeScript版。TypeScript版のテスト合格 |
| `shared/design-system` | 開発中 | Composeのテーマと基本コンポーネント |

## 更新履歴

| 日付 | 内容 |
| --- | --- |
| 2026-12-16 | フォルダ構成と初期文書を作成 |
| 2026-12-16 | 共通基盤5モジュールと Machine Link のPC側を実装。監視画面のレイアウトを1366×768〜1920×1080で確認 |
| 2026-12-16 | Machine Link の Android 操作端末アプリを作成。ドメイン層・制御・PCサーバーとの結合をJVMでテスト |
| 2026-12-16 | Machine Link の Android アプリを Linux でビルド（assembleDebug・testDebugUnitTest・lintDebug 通過） |
| 2026-12-16 | Android 端末への配置ツール（tools/android の doctor / deploy）を追加。クラウド環境に Android SDK のセットアップを保存 |
| 2026-12-16 | Hidden World を実装（PC: 問題生成・権威サーバー・Three.js の Operator 画面・開発用 Decoder 画面、Android: Decoder アプリ）。HUD を TS と Kotlin の共通フィクスチャで照合 |
| 2026-12-17 | Projection Director を実装（PC: コーナーピンの射影変換と形状検証・権威サーバー・Three.js の投影ウィンドウ・操作パネル、Android: グラスの略図 HUD と頭の向きによる調整を持つ調整アプリ）。デモ手順を追加 |
| 2026-12-17 | 進捗の「現在地」を追記。未着手アプリの備考を SPEC.md 作成済みの状態に更新 |
| 2026-12-17 | 全 7 本の PC デスクトップアプリを実装（02/03/04/06/08/09/10）。各アプリに BridgeServer・ブラウザ UI・単体テスト（計 24 件）・Vite ビルドを追加。全テスト通過（Linux） |
| 2026-12-17 | Gesture Studio を実装（Android: ドメイン層・DTW エンジン・6 プリセット・カスタムジェスチャー・HUD・6 タブ Compose UI）。ユニットテスト 26 件・assembleDebug・lint 0 件（Linux）。PC デスクトップ側は未実装 |
| 2026-12-17 | Sensor Fusion Lab を実装（Android: ドメイン層・SflEngine・校正・記録・HUD・7 タブ Compose UI）。ユニットテスト 15 件・assembleDebug・lint 0 件（Linux）。PC デスクトップ側・実機確認は未実施 |
| 2026-12-17 | Twin Operator を実装（Android: 決定的シミュレーター・8 エンティティ・4 シナリオ・タイムトラベル・HUD・6 タブ Compose UI）。ユニットテスト 16 件・assembleDebug・lint 0 件（Linux）。PC デスクトップ側（Three.js 3D）・実機確認は未実施 |
| 2026-12-17 | 全 10 本の実装完了。deploy.properties を 7 本（02/03/04/06/08/09/10）に追加。DEMO_RUNBOOK.md を作成。main-cvuy1n → main にマージし push 済み |
