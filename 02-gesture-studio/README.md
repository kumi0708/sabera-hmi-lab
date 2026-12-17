# Gesture Studio

[日本語](#日本語) | [English](#english)

---

## 日本語

![Gesture Studio — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**頭の動きを操作コマンドに変える。** 頭の動きの認識・学習を行い、外部アプリの操作に活用する。

**使い方:** 頭を動かす → スマホで認識・割り当て → PCで反応を確認。

**PC:** 認識・登録は端末側。PC出力時に必要。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


SABERA スマートグラスの頭部動作を学習し、PC・Android・OSC 機器へのアクションにマッピングするスタジオアプリです。

### 主な機能

| 機能 | 説明 |
|------|------|
| 校正 | 3 秒間の静止で頭部の基準位置を記録 |
| プリセット認識 | NOD / SHAKE / TILT 4 方向 / STATIC_HOLD の 6 種 |
| カスタムジェスチャー | 5 サンプル以上を収録し DTW で学習・認識 |
| マッピング | 認識結果を PC_KEY / LOCAL / OSC / NONE にバインド |
| PC ブリッジ | WebSocket（ポート 8704）経由で PC と接続 |
| HUD | グラス画面にリアルタイム状態を表示 |

### 技術構成

- Android（Kotlin + Jetpack Compose）
- 共有モジュール: `sabera-core`, `sabera-simulator`, `communication`, `design-system`, `sensor-fusion`
- 認識エンジン: DTW（正規化長 24 フレーム）+ HeadGestureDetector（NOD / SHAKE）+ 閾値ベース（TILT / STATIC_HOLD）
- PC 通信: `BridgeClient`（WebSocket プロトコル v1）

### ビルドと実行

```bash
# ビルド（JDK 17 + Android SDK が必要）
cd 02-gesture-studio/android
./gradlew :app:assembleDebug

# ユニットテスト（PC 環境で実行可能）
./gradlew :app:testDebugUnitTest
```

### 動作確認状況

- シミュレーター（JVM）: ユニットテスト 26 本 ✅
- assembleDebug: ✅（`app-debug.apk` 生成済み）
- 実機（SABERA）: **未確認**
- PC ブリッジ / デスクトップ側: **実装済み（Linuxビルド・テスト通過、実機未確認）**

### ディレクトリ構成

```
02-gesture-studio/
├── android/           Android アプリ本体
│   └── app/src/main/kotlin/dev/saberahmilab/gesturestudio/
│       ├── domain/    エンジン・プロトコル・HUD（Android 非依存）
│       ├── control/   StudioController
│       └── ui/        Compose タブ 6 枚
├── desktop/           PC デスクトップ
├── SPEC.md
└── README.md
```

---

## English

![Gesture Studio — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Turn head movements into controls.** Train head gestures and map recognition to external controls.

**How it works:** Move head → Recognize and map → See PC response.

**PC:** Recognition/training on Android; required for PC output.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


A studio app for SABERA smart glasses that learns head-movement gestures and maps them to actions on PC, Android, or OSC devices.

### Key Features

| Feature | Description |
|---------|-------------|
| Calibration | 3-second hold to record head reference |
| Preset gestures | NOD, SHAKE, TILT (4 dirs), STATIC_HOLD — 6 total |
| Custom gestures | Record 5+ samples, recognized via DTW |
| Mapping | Bind recognized gestures to PC_KEY / LOCAL / OSC / NONE |
| PC bridge | WebSocket on port 8704 |
| HUD | Real-time status on the glass display |

### Tech Stack

- Android (Kotlin + Jetpack Compose)
- Shared modules: `sabera-core`, `sabera-simulator`, `communication`, `design-system`, `sensor-fusion`
- Recognition: DTW (24-frame resampled), HeadGestureDetector (NOD/SHAKE), threshold-based (TILT/STATIC_HOLD)
- PC comms: `BridgeClient` (WebSocket protocol v1)

### Build & Run

```bash
cd 02-gesture-studio/android
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

### Verification Status

- JVM unit tests: 26 tests ✅
- assembleDebug: ✅
- Real hardware (SABERA): **not verified**
- PC bridge / desktop side: **implemented (Linux build/tests passed; hardware unverified)**
