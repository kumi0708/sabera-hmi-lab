# Twin Operator

[日本語](#日本語) | [English](#english)

## 日本語

倉庫デジタルツインと SABERA スマートグラスを双方向で連携し、設備状態の観測・シナリオ比較・タイムトラベルを行う HMI。

**状態: 開発中** — Android アプリ（6 タブ Compose UI）、決定的シミュレーター（8 エンティティ・4 シナリオ）、タイムトラベル（一時停止・巻き戻し・再生）を実装済み。Linux でビルド・単体テスト 16 件・lint 0 件が通過。PC 側 Three.js 3D・実機確認は未実施。

### 主な機能

| 機能 | 状態 |
| --- | --- |
| デジタルツイン（8 対象: AGV×3・蓄積エリア×2・充電器×1・コンベア×2） | ✅ シミュレーター実装済み |
| エンティティリンク（PC↔グラス選択同期） | ✅ ブリッジ経由で実装 |
| 時系列仮想センサー（稼働率・待ち行列・電池・温度） | ✅ 実装済み |
| シナリオ比較（正常・搬送遅延・設備故障・需要増） | ✅ 決定的 LCG で実装 |
| What-if 仮想操作 | ✅ シナリオ切替 + パラメーター対応 |
| タイムトラベル（一時停止・巻き戻し・再生・スナップショット） | ✅ 実装済み |
| PC 側 3D 倉庫（Three.js） | ❌ 未実装 |
| SABERA 実機接続 | ❌ 未確認 |

### 技術構成

- **Android（スマートフォン）**: Kotlin・Jetpack Compose・Coroutines
- **共有**: `sabera-core`・`sabera-simulator`・`communication`・`design-system`
- **PC 側（予定）**: Node.js / TypeScript + Three.js（未実装）
- **通信**: WebSocket ブリッジ（ポート 8706）・`twin.entity` / `twin.select` / `twin.scenario` / `twin.compare` / `twin.replay`

### ビルドと実行

```bash
# Android（Linux / macOS / Windows）
cd 03-twin-operator/android
# Windows の場合は gradlew.bat
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk

# 単体テスト
./gradlew :app:testDebugUnitTest
```

> **注意**: Android デバイスへのインストールには Android SDK が必要です。  
> SABERA 実機接続は SDK の導入後に別途確認が必要です（未確認）。  
> PC 側 Three.js 3D はまだ未実装です。

### 関連文書

- [開発仕様](SPEC.md)
- [プロジェクト全体](../README.md)
- [開発進捗](../DEVELOPMENT_STATUS.md)

---

## English

An HMI that bi-directionally links a warehouse digital twin with SABERA smart glasses, enabling equipment-state observation, scenario comparison, and time travel.

**Status: In development** — Android app (6-tab Compose UI), deterministic simulator (8 entities, 4 scenarios), and time travel (pause / rewind / replay) are implemented. Build, 16 unit tests, and lint pass on Linux. PC-side Three.js 3D and real-device testing are not yet done.

### Features

| Feature | Status |
| --- | --- |
| Digital twin (8 entities: 3 AGVs, 2 storage areas, 1 charger, 2 conveyors) | ✅ Simulator implemented |
| Entity link (PC ↔ glass selection sync) | ✅ Implemented via bridge |
| Time-series virtual sensors (utilization, queue, battery, temperature) | ✅ Implemented |
| Scenario comparison (normal, transport delay, equipment failure, demand increase) | ✅ Deterministic LCG |
| What-if virtual operation | ✅ Scenario switch + parameters |
| Time travel (pause, rewind, replay, snapshot) | ✅ Implemented |
| PC-side 3D warehouse (Three.js) | ❌ Not yet implemented |
| SABERA real-device connection | ❌ Not verified |

### Technology

- **Android (smartphone)**: Kotlin · Jetpack Compose · Coroutines
- **Shared**: `sabera-core` · `sabera-simulator` · `communication` · `design-system`
- **PC side (planned)**: Node.js / TypeScript + Three.js (not yet implemented)
- **Communication**: WebSocket bridge (port 8706) · `twin.entity` / `twin.select` / `twin.scenario` / `twin.compare` / `twin.replay`

### Build and run

```bash
# Android (Linux / macOS / Windows)
cd 03-twin-operator/android
# On Windows use gradlew.bat
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk

# Unit tests
./gradlew :app:testDebugUnitTest
```

> **Note**: An Android SDK is required to install on a device.  
> SABERA real-device connection requires the SDK and separate device testing (not verified).  
> PC-side Three.js 3D is not yet implemented.

### Related documents

- [Development spec](SPEC.md)
- [Project overview](../README.md)
- [Development status](../DEVELOPMENT_STATUS.md)
