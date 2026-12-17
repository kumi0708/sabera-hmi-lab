# 06 Urban Explorer

## 概要

![Urban Explorer — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**近くの公共施設や場所を調べる。** スマホの位置と施設データから最寄りの場所までの直線距離を表示する。方向や経路は案内しない。

**使い方:** 施設データを取得 → カテゴリを選択 → 施設名と直線距離を確認。

**PC:** 現在のデモはPCから施設データを配信。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


都市オープンデータのPOI（公共施設・Wi-Fi・医療・バス停・公園）をSABERAスマートグラスで探索するHMIアプリです。

- GPS位置情報から最近傍POIをHaversine直線距離で検索
- カテゴリフィルタ（複数選択可）
- **安全制約**: 距離はGPS直線距離のみ。方位矢印・視線推定・頭部の絶対向き推定は一切行わない。

## アーキテクチャ

| レイヤー | ファイル | 役割 |
|---|---|---|
| ドメイン | `UeProtocol`, `UeEngine`, `UeHud` | POI管理・Haversine計算・HUD構築 |
| コントロール | `UeController` | ブリッジ接続・位置更新 |
| ViewModel | `UeViewModel` | UI状態・カテゴリフィルタ |
| UI | `UeScreen`, `NearbyTab`, `PoiListTab`, `UeConnectTab` | 3タブUI |

## 接続

```
PC ブリッジサーバー (port 8709) ←→ Urban Explorer (Android)
                                ←→ SABERA グラス (SDK)
```

## テスト

JVM ユニットテスト: `UeProtocolTest` (4件), `UeEngineTest` (9件)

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

![Urban Explorer — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Find nearby places and facilities.** Show straight-line distance from phone location to a nearby POI; not route or bearing guidance.

**How it works:** Load POI data → Choose category → Read place and distance.

**PC:** Current demo uses a PC POI data source.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


An HMI app for exploring urban open data POIs (public facilities, Wi-Fi, medical, bus stops, parks) on SABERA smart glasses.

- Find nearest POI from GPS position using Haversine straight-line distance
- Category filter (multiple selection)
- **Safety constraint**: Distance is GPS straight-line only. No bearing arrows, gaze estimation, or absolute head orientation estimation.

## Architecture

| Layer | File | Role |
|---|---|---|
| Domain | `UeProtocol`, `UeEngine`, `UeHud` | POI management, Haversine calculation, HUD construction |
| Control | `UeController` | Bridge connection, position updates |
| ViewModel | `UeViewModel` | UI state, category filter |
| UI | `UeScreen`, `NearbyTab`, `PoiListTab`, `UeConnectTab` | 3-tab UI |

## Connection

```
PC Bridge Server (port 8709) ←→ Urban Explorer (Android)
                             ←→ SABERA Glasses (SDK)
```

## Tests

JVM unit tests: `UeProtocolTest` (4), `UeEngineTest` (9)

## Build Status

ビルド確認: シミュレーターなし / 実機なし（CIビルドのみ確認済み）
Build status: No simulator / No physical device (CI build only verified)
