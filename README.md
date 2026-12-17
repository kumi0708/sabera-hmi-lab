# sabera-hmi-lab

[日本語](#日本語) | [English](#english)

## 日本語

SABERAスマートグラス、リアルタイムグラフィックス、センサーフュージョン、AIエージェント、外部機器連携を用いた、次世代HMIの研究開発プロジェクトです。

> **現在の状態:** フォルダ構成と文書の準備段階です。アプリ本体は未実装です。

### アプリ

概要は仮のもので、正式仕様の確定後に更新します。

| No. | アプリ | 概要 |
| --- | --- | --- |
| 01 | [Machine Link](01-machine-link/README.md) | スマートグラスと機械・外部デバイスをつなぎ、状態の確認と操作を行うHMI。 |
| 02 | [Gesture Studio](02-gesture-studio/README.md) | ジェスチャー操作を作成、調整、検証するためのスタジオ。 |
| 03 | [Twin Operator](03-twin-operator/README.md) | デジタルツインを通じて、対象の監視と操作を行うオペレーター向けHMI。 |
| 04 | [Agent Commander](04-agent-commander/README.md) | 複数のAIエージェントへの指示と、進行状況の把握を行うコマンドセンター。 |
| 05 | [Projection Director](05-projection-director/README.md) | グラスを掛けたまま、プロジェクターの四隅（コーナーピン）を現場で合わせ込む投影調整ツール。 |
| 06 | [Urban Explorer](06-urban-explorer/README.md) | 街歩きに情報を重ね、都市の探索を広げるアプリ。 |
| 07 | [Hidden World](07-hidden-world/README.md) | グラスの装着者だけが秘密を見られる、2 人用の非対称協力脱出ゲーム。 |
| 08 | [VJ Conductor](08-vj-conductor/README.md) | 身体の動きや操作で、リアルタイム映像を指揮するVJ作品。 |
| 09 | [Signal Vision](09-signal-vision/README.md) | 目に見えない信号やデータを可視化する作品。 |
| 10 | [Sensor Fusion Lab](10-sensor-fusion-lab/README.md) | 複数のセンサー情報を統合し、その結果を観察、比較する実験環境。 |

### 共通モジュール

| モジュール | 役割（予定） |
| --- | --- |
| `shared/sabera-core` | SABERA連携の共通基盤 |
| `shared/sabera-simulator` | 実機なしで動作を確認するためのシミュレーター |
| `shared/sensor-fusion` | センサー情報の統合処理 |
| `shared/communication` | 外部機器やサービスとの通信 |
| `shared/design-system` | 共通のUI部品とデザイン規則 |

このほか、`tools/` に開発補助ツール（Android 端末への配置は [tools/android](tools/android/README.md)）、`docs/` に横断的な設計資料を置きます。

### 開発方針

- 各アプリを独立したプロジェクトとして管理し、個別にビルド、インストール、実行できるようにします。
- Kotlin / Androidを基本とし、必要に応じてUnity、Python、Three.js、ESP32などと連携します。
- Windowsをメインの開発環境とします。
- アプリを後から追加できる構成を保ちます。
- アプリ数を理由に品質を妥協せず、それぞれを完成度の高い作品に仕上げます。

### 文書

- [MASTER_SPEC.md](MASTER_SPEC.md) — 仕様書（現在は仮ファイル）
- [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) — 開発進捗
- [AGENTS.md](AGENTS.md) — AIエージェント向けの共通指示とアプリの追加手順
- [CLAUDE.md](CLAUDE.md) — Claude Code向けの指示

## English

Next-generation HMI research and development using SABERA smart glasses, real-time graphics, sensor fusion, AI agents, and external device integration.

> **Current status:** The folder structure and documents are being prepared. No apps have been implemented yet.

### Apps

These summaries are provisional and will be updated once the specification is finalized.

| No. | App | Summary |
| --- | --- | --- |
| 01 | [Machine Link](01-machine-link/README.md) | An HMI that links smart glasses to machines and external devices for monitoring and control. |
| 02 | [Gesture Studio](02-gesture-studio/README.md) | A studio for creating, tuning, and testing gesture-based interactions. |
| 03 | [Twin Operator](03-twin-operator/README.md) | An operator HMI for monitoring and controlling systems through their digital twins. |
| 04 | [Agent Commander](04-agent-commander/README.md) | A command center for directing multiple AI agents and tracking their progress. |
| 05 | [Projection Director](05-projection-director/README.md) | A projection calibration tool for aligning a projector's four corners (corner-pin) on site while wearing the glasses. |
| 06 | [Urban Explorer](06-urban-explorer/README.md) | An app that enriches city exploration with contextual information. |
| 07 | [Hidden World](07-hidden-world/README.md) | A two-player asymmetric co-op escape game in which only the glasses wearer can see the secrets. |
| 08 | [VJ Conductor](08-vj-conductor/README.md) | A VJ work for conducting real-time visuals through movement and control input. |
| 09 | [Signal Vision](09-signal-vision/README.md) | A work that visualizes otherwise invisible signals and data. |
| 10 | [Sensor Fusion Lab](10-sensor-fusion-lab/README.md) | An experimental environment for fusing multiple sensor inputs and comparing the results. |

### Shared modules

| Module | Planned role |
| --- | --- |
| `shared/sabera-core` | Common foundation for SABERA integration |
| `shared/sabera-simulator` | Simulator for development without the device |
| `shared/sensor-fusion` | Sensor fusion processing |
| `shared/communication` | Communication with external devices and services |
| `shared/design-system` | Shared UI components and design rules |

In addition, `tools/` holds development utilities (deploying to an Android phone: [tools/android](tools/android/README.md)) and `docs/` holds cross-project design documents.

### Development principles

- Each app is an independent project that can be built, installed, and run on its own.
- Kotlin / Android is the foundation, integrating with Unity, Python, Three.js, ESP32, and others as needed.
- Windows is the primary development environment.
- The structure stays open to additional apps.
- Quality is never compromised because of the number of apps; each one aims to be a polished work in its own right.

### Documents

Documents other than the READMEs are in Japanese.

- [MASTER_SPEC.md](MASTER_SPEC.md) — Specification (currently a placeholder)
- [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) — Development status
- [AGENTS.md](AGENTS.md) — Common instructions for AI agents, including how to add an app
- [CLAUDE.md](CLAUDE.md) — Instructions for Claude Code
