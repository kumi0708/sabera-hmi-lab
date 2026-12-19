# SABERA HMI LAB

[日本語](#日本語) | [English](#english)

## 日本語

**スマートグラスを、見るだけのデバイスから操作・協働・計測のためのHMIへ。**

SABERA・Android・PCを連携させ、ゲーム、産業IoT、デジタルツイン、AI、映像演出、都市データ、センサー研究を体験する10本の独立アプリです。

> 全10本のAndroidアプリとPC側アプリを実装済み（Linux CIビルド・単体テスト通過との記録）。Android端末・SABERA実機の確認は未実施です。以下は利用イメージを伝えるための**概念図（実際の画面キャプチャではありません）**です。

### アプリ一覧とPCの役割

| アプリ | 何をする？ | PC側の役割 | Bridge |
| --- | --- | --- | --- |
| [01 Machine Link](#machine-link) | 仮想工場をグラスから監視・操作 | 仮想設備の3D監視と制御 | 8701 |
| [02 Gesture Studio](#gesture-studio) | 頭の動きを操作コマンドに変える | 認識結果の粒子・ログ表示 | 8704 |
| [03 Twin Operator](#twin-operator) | 倉庫のデジタルツインを監視する | 仮想倉庫の3Dビュー | 8706 |
| [04 Agent Commander](#agent-commander) | AIエージェントの進捗を見守る | セッションの進捗・レビュー待ち | 8708 |
| [05 Projection Director](#projection-director) | 投影面を見ながら四隅を調整 | 四隅を変形した映像の出力 | 8703 |
| [06 Urban Explorer](#urban-explorer) | 近くの公共施設や場所を調べる | 周辺施設データの配信・一覧 | 8709 |
| [07 Hidden World](#hidden-world) | 秘密情報を伝え合う2人用脱出ゲーム | 探索担当の操作画面（PCなしも可） | 8702 |
| [08 VJ Conductor](#vj-conductor) | 頭の動きでライブ映像を演出する | WebGLステージで映像を生成 | 8707 |
| [09 Signal Vision](#signal-vision) | 通信欠損と信号データの鮮度を検証 | 仮想交差点・障害注入 | 8710 |
| [10 Sensor Fusion Lab](#sensor-fusion-lab) | 姿勢センサーの精度を研究する | センサー波形・比較グラフ | 8705 |

### 10アプリの利用イメージ

#### Machine Link

![Machine Link — PC, Android and SABERA HUD conceptual diagram](01-machine-link/docs/overview.svg)

**仮想工場をグラスから監視・操作。** 工場の設備状態を手元の画面を見ずに確認する。

**使い方:** 仮想設備を選択 → スマホで安全確認・開始 → 稼働状態をHUDで確認。

**PC:** 必須（仮想設備の状態管理）。

[詳細・セットアップ](01-machine-link/README.md) · [仕様書](01-machine-link/SPEC.md)

---

#### Gesture Studio

![Gesture Studio — PC, Android and SABERA HUD conceptual diagram](02-gesture-studio/docs/overview.svg)

**頭の動きを操作コマンドに変える。** 頭の動きの認識・学習を行い、外部アプリの操作に活用する。

**使い方:** 頭を動かす → スマホで認識・割り当て → PCで反応を確認。

**PC:** 認識・登録は端末側。PC出力時に必要。

[詳細・セットアップ](02-gesture-studio/README.md) · [仕様書](02-gesture-studio/SPEC.md)

---

#### Twin Operator

![Twin Operator — PC, Android and SABERA HUD conceptual diagram](03-twin-operator/docs/overview.svg)

**倉庫のデジタルツインを監視する。** 搬送ロボットなどの仮想設備を選び、稼働状況やシナリオの違いを確認する。

**使い方:** PCの仮想倉庫を表示 → スマホで対象を選択 → グラスで設備状態を確認。

**PC:** フルデモに必須（3Dビュー・状態同期）。

[詳細・セットアップ](03-twin-operator/README.md) · [仕様書](03-twin-operator/SPEC.md)

---

#### Agent Commander

![Agent Commander — PC, Android and SABERA HUD conceptual diagram](04-agent-commander/docs/overview.svg)

**AIエージェントの進捗を見守る。** 複数のAI作業の進捗とレビュー待ちを確認する。危険な操作の承認はPCで人が行う。

**使い方:** PCからイベントを配信 → スマホでセッション確認 → グラスでレビューを確認・保留。

**PC:** 必須（エージェントイベント配信）。

[詳細・セットアップ](04-agent-commander/README.md) · [仕様書](04-agent-commander/SPEC.md)

---

#### Projection Director

![Projection Director — PC, Android and SABERA HUD conceptual diagram](05-projection-director/docs/overview.svg)

**投影面を見ながら四隅を調整。** プロジェクターの映像の歪みを現場で調整する。PC画面でもプレビューできる。

**使い方:** PCから映像を出力 → 調整する頂点を選択 → 歪みを補正しプレビュー。

**PC:** 必須（映像出力・変形処理）。

[詳細・セットアップ](05-projection-director/README.md) · [仕様書](05-projection-director/SPEC.md)

---

#### Urban Explorer

![Urban Explorer — PC, Android and SABERA HUD conceptual diagram](06-urban-explorer/docs/overview.svg)

**近くの公共施設や場所を調べる。** スマホの位置と施設データから最寄りの場所までの直線距離を表示する。方向や経路は案内しない。

**使い方:** 施設データを取得 → カテゴリを選択 → 施設名と直線距離を確認。

**PC:** 現在のデモはPCから施設データを配信。

[詳細・セットアップ](06-urban-explorer/README.md) · [仕様書](06-urban-explorer/SPEC.md)

---

#### Hidden World

![Hidden World — PC, Android and SABERA HUD conceptual diagram](07-hidden-world/docs/overview.svg)

**秘密情報を伝え合う2人用脱出ゲーム。** 探索担当はPCまたはスマホで装置を操作し、グラス担当は秘密のヒントを読む。声で協力しながら脱出する。

**使い方:** 探索担当が装置を調べる → グラス担当がヒントを読む → 声で伝え合い謎を解く。

**PCは任意です。** Android画面上部の「PC連携」「PCなし」で遊び方を選びます。

[詳細・セットアップ](07-hidden-world/README.md) · [仕様書](07-hidden-world/SPEC.md)

---

#### VJ Conductor

![VJ Conductor — PC, Android and SABERA HUD conceptual diagram](08-vj-conductor/docs/overview.svg)

**頭の動きでライブ映像を演出する。** 頭の動きやタップでPCの映像パラメータを変える。映像の出力はPCが担当する。

**使い方:** 頭を動かす・タップ → スマホで感度を調整 → PC映像とHUDに反映。

**PC:** 必須（映像レンダリング）。

[詳細・セットアップ](08-vj-conductor/README.md) · [仕様書](08-vj-conductor/SPEC.md)

---

#### Signal Vision

![Signal Vision — PC, Android and SABERA HUD conceptual diagram](09-signal-vision/docs/overview.svg)

**通信欠損と信号データの鮮度を検証。** 仮想交差点の信号データに欠落や遅延を注入し、不明・期限切れの扱いを研究する。横断・運転には使用しない。

**使い方:** PCで仮想信号を生成 → 遅延・欠落を注入 → HUDが不明・期限切れに変化。

**PC:** 研究デモに必須（仮想信号・障害注入）。

[詳細・セットアップ](09-signal-vision/README.md) · [仕様書](09-signal-vision/SPEC.md)

---

#### Sensor Fusion Lab

![Sensor Fusion Lab — PC, Android and SABERA HUD conceptual diagram](10-sensor-fusion-lab/docs/overview.svg)

**姿勢センサーの精度を研究する。** 頭部の動きから姿勢を推定し、校正・記録・波形の比較を行う。

**使い方:** 頭を動かす → センサー値を校正・記録 → HUDとグラフで変化を比較。

**PC:** 端末側で計測・校正。PC分析時に必要。

[詳細・セットアップ](10-sensor-fusion-lab/README.md) · [仕様書](10-sensor-fusion-lab/SPEC.md)


### 接続構成

PC（Node.js / ブラウザ） ⇄ **WebSocket** ⇄ Android（Kotlin / Compose） ⇄ **SABERA SDK / BLE** ⇄ SABERA（HUD・タッチ・IMU）

PC連携を使わない場合でも一部の端末側処理は設計上可能ですが、単独動作は未検証です。現在の10本のフルデモにはPC側の連携を用意しています。

### 共通モジュール

| モジュール | 役割 |
| --- | --- |
| `shared/sabera-core` | SDK連携・HUD・ジェスチャー |
| `shared/sabera-simulator` | 実機なしのHUDプレビュー・仮想入力 |
| `shared/sensor-fusion` | センサー補正・姿勢推定 |
| `shared/communication` | Android / TypeScriptブリッジ通信 |
| `shared/design-system` | Compose共通UI |

### 開発・デモ

Android: Kotlin / Jetpack Compose / compileSdk 37 / minSdk 31。PC: Node.js 22以上 / TypeScript / Vite / Three.js / Vitest。

- [当日のデモ手順](DEMO_RUNBOOK.md)
- [マスター仕様](MASTER_SPEC.md)
- [開発進捗・テスト記録](DEVELOPMENT_STATUS.md)
- [AIエージェント向けルール](AGENTS.md)

---

## English

**From passive information display to wearable interaction, collaboration and measurement.**

Ten independent HMI apps connecting SABERA smart glasses, Android and PC across games, industry, digital twins, AI, visual performance, urban data and sensor research.

> All ten Android and PC-side apps are implemented according to the recorded Linux build/unit-test results. Physical Android and SABERA device testing is pending. The diagrams below are conceptual illustrations, not screenshots.

### Apps and PC roles

| App | Purpose | PC role | Bridge |
| --- | --- | --- | --- |
| [Machine Link](01-machine-link/README.md) | Monitor and control a virtual factory | Virtual equipment monitor and control | 8701 |
| [Gesture Studio](02-gesture-studio/README.md) | Turn head movements into controls | Gesture particles and event log | 8704 |
| [Twin Operator](03-twin-operator/README.md) | Monitor a warehouse digital twin | 3D virtual warehouse | 8706 |
| [Agent Commander](04-agent-commander/README.md) | Monitor AI agent progress | Agent progress and pending reviews | 8708 |
| [Projection Director](05-projection-director/README.md) | Align a projection while viewing it | Corner-warped visual output | 8703 |
| [Urban Explorer](06-urban-explorer/README.md) | Find nearby places and facilities | POI data delivery and list | 8709 |
| [Hidden World](07-hidden-world/README.md) | Escape game with private clues | Optional Operator screen | 8702 |
| [VJ Conductor](08-vj-conductor/README.md) | Control live visuals with head motion | WebGL stage rendering | 8707 |
| [Signal Vision](09-signal-vision/README.md) | Test signal-data freshness and faults | Simulated intersections and fault injection | 8710 |
| [Sensor Fusion Lab](10-sensor-fusion-lab/README.md) | Study motion-sensor performance | Sensor traces and comparison charts | 8705 |

### Machine Link — Monitor and control a virtual factory

![Machine Link — PC, Android and SABERA HUD conceptual diagram](01-machine-link/docs/overview.svg)

**Monitor and control a virtual factory.** Observe equipment without looking down at a screen.

**How it works:** Select equipment → Arm and start on phone → Check status on HUD.

**PC:** Required — authoritative virtual equipment state.

[App guide](01-machine-link/README.md) · [Specification](01-machine-link/SPEC.md)

---

### Gesture Studio — Turn head movements into controls

![Gesture Studio — PC, Android and SABERA HUD conceptual diagram](02-gesture-studio/docs/overview.svg)

**Turn head movements into controls.** Train head gestures and map recognition to external controls.

**How it works:** Move head → Recognize and map → See PC response.

**PC:** Recognition/training on Android; required for PC output.

[App guide](02-gesture-studio/README.md) · [Specification](02-gesture-studio/SPEC.md)

---

### Twin Operator — Monitor a warehouse digital twin

![Twin Operator — PC, Android and SABERA HUD conceptual diagram](03-twin-operator/docs/overview.svg)

**Monitor a warehouse digital twin.** Select virtual equipment and examine operating conditions and scenarios.

**How it works:** Open virtual warehouse → Select an entity → Read status on HUD.

**PC:** Required for full demo — 3D view and synchronization.

[App guide](03-twin-operator/README.md) · [Specification](03-twin-operator/SPEC.md)

---

### Agent Commander — Monitor AI agent progress

![Agent Commander — PC, Android and SABERA HUD conceptual diagram](04-agent-commander/docs/overview.svg)

**Monitor AI agent progress.** Monitor multiple AI sessions and pending reviews. Risky actions require human decisions on the PC.

**How it works:** Stream PC events → Inspect sessions → Acknowledge / defer review.

**PC:** Required — agent event source.

[App guide](04-agent-commander/README.md) · [Specification](04-agent-commander/SPEC.md)

---

### Projection Director — Align a projection while viewing it

![Projection Director — PC, Android and SABERA HUD conceptual diagram](05-projection-director/docs/overview.svg)

**Align a projection while viewing it.** Adjust the four corners of a projected image; preview on the PC without a projector.

**How it works:** Output test image → Select a corner → Adjust and preview.

**PC:** Required — output and image transformation.

[App guide](05-projection-director/README.md) · [Specification](05-projection-director/SPEC.md)

---

### Urban Explorer — Find nearby places and facilities

![Urban Explorer — PC, Android and SABERA HUD conceptual diagram](06-urban-explorer/docs/overview.svg)

**Find nearby places and facilities.** Show straight-line distance from phone location to a nearby POI; not route or bearing guidance.

**How it works:** Load POI data → Choose category → Read place and distance.

**PC:** Current demo uses a PC POI data source.

[App guide](06-urban-explorer/README.md) · [Specification](06-urban-explorer/SPEC.md)

---

### Hidden World — Escape game with private clues

![Hidden World — PC, Android and SABERA HUD conceptual diagram](07-hidden-world/docs/overview.svg)

**Escape game with private clues.** One player operates equipment on a PC or phone. The other reads private clues on SABERA. Talk to solve puzzles together.

**How it works:** Operator inspects device → Decoder reads clue → Discuss and solve.

**PC optional.** Choose PC mode (PC連携) or phone mode (PCなし) at the top of the Android app.

[App guide](07-hidden-world/README.md) · [Specification](07-hidden-world/SPEC.md)

---

### VJ Conductor — Control live visuals with head motion

![VJ Conductor — PC, Android and SABERA HUD conceptual diagram](08-vj-conductor/docs/overview.svg)

**Control live visuals with head motion.** Map head motion and taps to visual parameters; the PC renders the output.

**How it works:** Move head / tap → Tune mapping → Watch stage and HUD.

**PC:** Required — visual rendering.

[App guide](08-vj-conductor/README.md) · [Specification](08-vj-conductor/SPEC.md)

---

### Signal Vision — Test signal-data freshness and faults

![Signal Vision — PC, Android and SABERA HUD conceptual diagram](09-signal-vision/docs/overview.svg)

**Test signal-data freshness and faults.** Inject delay or loss into simulated signal data and study stale/unknown handling. Not for crossing or driving.

**How it works:** Generate simulated data → Inject delay or loss → Observe stale / unknown.

**PC:** Required for research demo — simulated signals and fault injection.

[App guide](09-signal-vision/README.md) · [Specification](09-signal-vision/SPEC.md)

---

### Sensor Fusion Lab — Study motion-sensor performance

![Sensor Fusion Lab — PC, Android and SABERA HUD conceptual diagram](10-sensor-fusion-lab/docs/overview.svg)

**Study motion-sensor performance.** Estimate head pose; calibrate, record and compare sensor traces.

**How it works:** Move head → Calibrate / record → Compare HUD and traces.

**PC:** Capture/calibration on Android; needed for PC analysis.

[App guide](10-sensor-fusion-lab/README.md) · [Specification](10-sensor-fusion-lab/SPEC.md)


### Architecture and setup

PC (Node.js / browser) ⇄ WebSocket ⇄ Android (Kotlin / Compose) ⇄ SABERA SDK / BLE ⇄ SABERA (HUD, touch, IMU).

Some Android-side processing is designed to work without PC integration, but standalone operation has not been verified. All ten full demos provide PC companion apps.

Shared modules: `sabera-core`, `sabera-simulator`, `sensor-fusion`, `communication`, `design-system`.

Android: Kotlin / Compose / compileSdk 37 / minSdk 31. PC: Node.js 22+ / TypeScript / Vite / Three.js / Vitest.

- [Demo runbook](DEMO_RUNBOOK.md) · [Master spec](MASTER_SPEC.md) · [Development status](DEVELOPMENT_STATUS.md) · [Agent instructions](AGENTS.md)
