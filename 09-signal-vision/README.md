# 09 Signal Vision

## 概要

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
