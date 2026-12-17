# 04 Agent Commander

## 概要

![Agent Commander — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**AIエージェントの進捗を見守る。** 複数のAI作業の進捗とレビュー待ちを確認する。危険な操作の承認はPCで人が行う。

**使い方:** PCからイベントを配信 → スマホでセッション確認 → グラスでレビューを確認・保留。

**PC:** 必須（エージェントイベント配信）。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


AIコーディングエージェントの進行状況をSABERAスマートグラスで観測し、レビュー要求を確認するHMIアプリです。

- エージェントのワークフローフェーズ（計画→実装→テスト→レビュー→完了）をリアルタイム表示
- 複数セッションを同時監視
- 保留中のレビュー要求をグラスから「確認済み」にマーク可能
- **安全制約**: グラスからは確認・保留のみ。シェル実行・Git Push等の承認はPC上の公式ツールで人間が実行。

## アーキテクチャ

| レイヤー | ファイル | 役割 |
|---|---|---|
| ドメイン | `AcProtocol`, `AcEngine`, `AcHud` | セッション管理・重複排除・HUD構築 |
| コントロール | `AcController` | ブリッジ接続・グラス連携 |
| ViewModel | `AcViewModel` | UI状態管理 |
| UI | `AcScreen`, `SessionsTab`, `ReviewsTab`, `ConnectTab` | Jetpack Compose 3タブUI |

## 接続

```
PC ブリッジサーバー (port 8708) ←→ Agent Commander (Android)
                                 ←→ SABERA グラス (SDK)
```

## テスト

JVM ユニットテスト: `AcProtocolTest` (4件), `AcEngineTest` (13件)

```bash
cd android && ./gradlew :app:testDebugUnitTest
```

## ビルド

```bash
cd android
ANDROID_HOME=/path/to/sdk ./gradlew :app:assembleDebug
```

---

## Overview

![Agent Commander — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Monitor AI agent progress.** Monitor multiple AI sessions and pending reviews. Risky actions require human decisions on the PC.

**How it works:** Stream PC events → Inspect sessions → Acknowledge / defer review.

**PC:** Required — agent event source.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


An HMI app for observing AI coding agent progress and confirming review requests on SABERA smart glasses.

- Real-time display of agent workflow phases (Plan→Implement→Test→Review→Done)
- Monitor multiple sessions simultaneously
- Mark pending review requests as acknowledged from the glasses
- **Safety constraint**: Glasses are for acknowledgment only. Shell execution, Git push approvals, etc. must be performed by a human using official PC tools.

## Architecture

| Layer | File | Role |
|---|---|---|
| Domain | `AcProtocol`, `AcEngine`, `AcHud` | Session management, deduplication, HUD construction |
| Control | `AcController` | Bridge connection, glass integration |
| ViewModel | `AcViewModel` | UI state management |
| UI | `AcScreen`, `SessionsTab`, `ReviewsTab`, `ConnectTab` | Jetpack Compose 3-tab UI |

## Connection

```
PC Bridge Server (port 8708) ←→ Agent Commander (Android)
                             ←→ SABERA Glasses (SDK)
```

## Tests

JVM unit tests: `AcProtocolTest` (4), `AcEngineTest` (13)

## Build Status

ビルド確認: シミュレーターなし / 実機なし（CIビルドのみ確認済み）
Build status: No simulator / No physical device (CI build only verified)
