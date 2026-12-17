# 09 Signal Vision

## 概要

![Signal Vision — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**通信欠損と信号データの鮮度を検証。** 仮想交差点の信号データに欠落や遅延を注入し、不明・期限切れの扱いを研究する。横断・運転には使用しない。

**使い方:** PCで仮想信号を生成 → 遅延・欠落を注入 → HUDが不明・期限切れに変化。

**PC:** 研究デモに必須（仮想信号・障害注入）。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


信号データ研究用HMIアプリです。シミュレーター・リプレイ・認可済みLIVEデータをSABERAスマートグラスで観測し、フォルト注入（遅延・欠落・順序逆転・異ID）を研究目的で試験できます。

- 信号フェーズ（赤・青・遷移・不明）と鮮度状態をリアルタイム表示
- フォルト注入: delay, drop, reorder, wrong_id
- **安全制約**: 「進め」「渡れ」等の行動指示を一切生成しない。公道横断・運転には使用しない。グラスに常時「RESEARCH / NOT FOR CROSSING」ラベルを表示。

## アーキテクチャ

| レイヤー | ファイル | 役割 |
|---|---|---|
| ドメイン | `SvProtocol`, `SvEngine`, `SvHud` | フレーム管理・鮮度計算・HUD構築 |
| コントロール | `SvController` | ブリッジ接続・フォルト注入 |
| ViewModel | `SvViewModel` | UI状態管理 |
| UI | `SvScreen`, `MonitorTab`, `FrameListTab`, `SvConnectTab` | 3タブUI |

## 接続

```
PC ブリッジサーバー (port 8710) ←→ Signal Vision (Android)
                                ←→ SABERA グラス (SDK)
```

## テスト

JVM ユニットテスト: `SvProtocolTest` (4件), `SvEngineTest` (12件)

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

![Signal Vision — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Test signal-data freshness and faults.** Inject delay or loss into simulated signal data and study stale/unknown handling. Not for crossing or driving.

**How it works:** Generate simulated data → Inject delay or loss → Observe stale / unknown.

**PC:** Required for research demo — simulated signals and fault injection.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


A signal data research HMI app. Observe simulator, replay, and authorized LIVE signal data on SABERA smart glasses, with fault injection (delay, drop, reorder, wrong ID) for research purposes.

- Real-time display of signal phase (red, green, transition, unknown) and freshness state
- Fault injection: delay, drop, reorder, wrong_id
- **Safety constraint**: Never generates "proceed" or "cross" action directives. Must not be used for road crossing or driving. Always shows "RESEARCH / NOT FOR CROSSING" label on the glasses.

## Architecture

| Layer | File | Role |
|---|---|---|
| Domain | `SvProtocol`, `SvEngine`, `SvHud` | Frame management, freshness calculation, HUD construction |
| Control | `SvController` | Bridge connection, fault injection |
| ViewModel | `SvViewModel` | UI state management |
| UI | `SvScreen`, `MonitorTab`, `FrameListTab`, `SvConnectTab` | 3-tab UI |

## Connection

```
PC Bridge Server (port 8710) ←→ Signal Vision (Android)
                             ←→ SABERA Glasses (SDK)
```

## Tests

JVM unit tests: `SvProtocolTest` (4), `SvEngineTest` (12)

## Build Status

ビルド確認: シミュレーターなし / 実機なし（CIビルドのみ確認済み）
Build status: No simulator / No physical device (CI build only verified)
