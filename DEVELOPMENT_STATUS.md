# 開発進捗

最終更新: 2026-12-17

## 現在のフェーズ

**共通基盤とMachine Linkを開発中**。仕様書v2.0を採用。SABERA実機は全作品未検証。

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
- [x] 正式なMASTER_SPEC.mdの配置
- [ ] 正式仕様に基づく各READMEの更新
- [ ] 開発環境の構築とSDKの導入

## アプリ

| No. | アプリ | 状態 | 実機確認 | 備考 |
| --- | --- | --- | --- | --- |
| 01 | [Machine Link](01-machine-link/README.md) | 開発中 | 未 | PC・Android SIM。詳細は [検証記録](01-machine-link/docs/TEST_REPORT.md) |
| 02 | [Gesture Studio](02-gesture-studio/README.md) | 未着手 | 未 | 個別仕様あり |
| 03 | [Twin Operator](03-twin-operator/README.md) | 未着手 | 未 | 個別仕様あり |
| 04 | [Agent Commander](04-agent-commander/README.md) | 未着手 | 未 | 個別仕様あり |
| 05 | [Projection Director](05-projection-director/README.md) | 開発中 | 未 | 射影変換・格子プレビュー |
| 06 | [Urban Explorer](06-urban-explorer/README.md) | 未着手 | 未 | 個別仕様あり |
| 07 | [Hidden World](07-hidden-world/README.md) | 開発中 | 未 | 3問のサーバー用ロジック |
| 08 | [VJ Conductor](08-vj-conductor/README.md) | 未着手 | 未 | 個別仕様あり |
| 09 | [Signal Vision](09-signal-vision/README.md) | 未着手 | 未 | 個別仕様あり |
| 10 | [Sensor Fusion Lab](10-sensor-fusion-lab/README.md) | 未着手 | 未 | 個別仕様あり |

## 共通モジュール

| モジュール | 状態 | 備考 |
| --- | --- | --- |
| `shared/sabera-core` | 開発中 | 共通モジュールの実装あり。実機未確認 |
| `shared/sabera-simulator` | 開発中 | 共通モジュールの実装あり。実機未確認 |
| `shared/sensor-fusion` | 開発中 | 共通モジュールの実装あり。実機未確認 |
| `shared/communication` | 開発中 | 共通モジュールの実装あり。実機未確認 |
| `shared/design-system` | 開発中 | 共通モジュールの実装あり。実機未確認 |

## 更新履歴

| 日付 | 内容 |
| --- | --- |
| 2026-12-17 | Machine LinkのAndroid SIM操作画面と切断時HUD消去、遅延命令対策、05の格子と07のゲームロジックを追加 |
| 2026-12-16 | フォルダ構成と初期文書を作成 |
