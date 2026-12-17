# sabera-hmi-lab

[日本語](#日本語) | [English](#english)

---

## 日本語

SABERAスマートグラスを中心に、リアルタイムグラフィックス・センサーフュージョン・AIエージェント・外部機器連携を扱う次世代HMI研究開発プロジェクトです。全10本のアプリとPC側ブリッジサーバーを実装しています。

> **現在の状態:** 全10本のAndroidアプリ（debug APK）とPC側デスクトップアプリを実装済み（Linux ビルド・単体テスト通過）。実機確認は未実施。

---

### システム全体の構成

```
┌─────────────────────────────────────────────────────────┐
│                    PC（ブラウザ + Node.js）               │
│  ┌────────────┐   WebSocket    ┌────────────────────┐   │
│  │  監視UI    │◄──────────────►│  Bridge Server     │   │
│  │ (Vite/TS) │                │ (Node.js / TypeScript) │
│  └────────────┘                └─────────┬──────────┘   │
└─────────────────────────────────────────│───────────────┘
                                          │ Wi-Fi / WebSocket
┌─────────────────────────────────────────│───────────────┐
│                 Android スマートフォン    │               │
│  ┌────────────────────┐                 │               │
│  │  Android アプリ    │◄────────────────┘               │
│  │  (Kotlin + Compose)│   BridgeClient                  │
│  └──────────┬─────────┘                                 │
└─────────────│─────────────────────────────────────────-─┘
              │ SABERA SDK（Bluetooth / USB）
┌─────────────▼──────────────┐
│   SABERA スマートグラス     │
│   HUD オーバーレイ表示      │
└────────────────────────────┘
```

---

### アプリ一覧

| No. | アプリ | 分野 | ポート |
| --- | --- | --- | --- |
| 01 | [Machine Link](#01-machine-link) | 産業IoT | 8701 |
| 02 | [Gesture Studio](#02-gesture-studio) | ジェスチャーUI | 8704 |
| 03 | [Twin Operator](#03-twin-operator) | デジタルツイン | 8706 |
| 04 | [Agent Commander](#04-agent-commander) | AIエージェント | 8708 |
| 05 | [Projection Director](#05-projection-director) | 投影調整 | 8703 |
| 06 | [Urban Explorer](#06-urban-explorer) | 街歩きAR | 8709 |
| 07 | [Hidden World](#07-hidden-world) | ARゲーム | 8702 |
| 08 | [VJ Conductor](#08-vj-conductor) | リアルタイム映像 | 8707 |
| 09 | [Signal Vision](#09-signal-vision) | 研究・可視化 | 8710 |
| 10 | [Sensor Fusion Lab](#10-sensor-fusion-lab) | センサー研究 | 8705 |

---

### 01 Machine Link

**スマートグラスと機械・外部デバイスをつなぎ、状態の確認と操作を行うHMI。**

工場や作業現場で、機械の状態をグラスのHUDに表示しながら両手を空けたまま操作できます。PC側が仮想生産セルの権威サーバーとして動作し、稼働率・温度・タイムラインをリアルタイムで配信します。

```
┌──────────────────────────────────────────────────────────┐
│  PC 監視画面（3D + タイムライン）                         │
│  ┌────────────────┐  ┌──────────────────────────────┐   │
│  │  Three.js      │  │  タイムライン                 │   │
│  │  生産セル 3D   │  │  ■■■□□□ Equipment A: 67%  │   │
│  │  🔵 Robot A   │  │  ■■■■□□ Equipment B: 72%  │   │
│  │  🟢 Conveyor  │  │  ⚠ エラー 14:32             │   │
│  └────────────────┘  └──────────────────────────────┘   │
└──────────────────────────────────────────────────────────┘
                           ↕ WebSocket
┌──────────────────────────────────────────────────────────┐
│  グラス HUD                                               │
│  ┌────────────────────────────────────┐                  │
│  │  [MACHINE LINK]                    │                  │
│  │  Equipment A  ● RUNNING  67%      │                  │
│  │  Equipment B  ● RUNNING  72%      │                  │
│  │  Equipment C  ⚠ ERROR            │                  │
│  │  TAP: 詳細  DOUBLE: リセット      │                  │
│  └────────────────────────────────────┘                  │
└──────────────────────────────────────────────────────────┘
```

**実装:** Android（Kotlin・Compose）/ PC（Node.js・Three.js・TypeScript）

---

### 02 Gesture Studio

**ジェスチャー操作を作成、調整、検証するためのスタジオ。**

DTW（動的時間伸縮法）ベースのジェスチャー認識エンジンで、6種類のプリセット＋カスタムジェスチャーをサポート。認識結果をPC側でリアルタイムにパーティクルビジュアライザーに反映します。

```
┌─────────────────────────────────────────────────────────┐
│  PC ビジュアライザー                                     │
│                                                          │
│       ✦ · · ✦ ·   TAP          ● confidence: 94%      │
│     · ✦ ✦ · · ✦ ·                                     │
│   · · ✦ ✦ ✦ · · ✦  ← パーティクルが種類ごとの色で飛ぶ │
│     · ✦ · · ✦ · ·                                     │
│         · · ✦                                           │
│                                                          │
│  ログ:                                                   │
│  SWIPE_RIGHT    87%   14:35:21                           │
│  TAP            94%   14:35:19                           │
│  DOUBLE_TAP     91%   14:35:17                           │
└─────────────────────────────────────────────────────────┘

ジェスチャー種別 → パーティクル色
  TAP          → 紫
  DOUBLE_TAP   → ピンク
  SWIPE_LEFT   → 青
  SWIPE_RIGHT  → 緑
  SWIPE_UP     → オレンジ
  SWIPE_DOWN   → シアン
  HOLD         → 黄
```

**実装:** Android（DTW認識エンジン・6タブ Compose UI）/ PC（BridgeServer・Canvas パーティクル）

---

### 03 Twin Operator

**デジタルツインを通じて、対象の監視と操作を行うオペレーター向けHMI。**

決定的シミュレーターで8エンティティ・4シナリオを再現。PC側にはThree.jsで3Dのデジタルツインビューを表示し、カメラが自動で周回しながらロボットや搬送機の動きをリアルタイムに反映します。

```
┌──────────────────────────────────────────────────────────┐
│  PC 3D ツインビュー（Three.js）                           │
│                                                          │
│         ·  ·  ·  ·  ·  ·  ·  ·  ·  ·   ← グリッド床    │
│      ·     ┌───┐              ┌───┐     ·               │
│   ·        │🔵│  ──────────  │🔵│        ·             │
│      ·     │RA│  Conveyor    │RB│     ·                 │
│         ·  └───┘              └───┘   ·                  │
│      ·        ◉ Sensor                  ·               │
│         ·  ·  ·  ·  ·  ·  ·  ·  ·  ·                   │
│                                                          │
│  🔵 Robot(青)  🟢 Conveyor(緑)  🟠 Sensor(橙)           │
└──────────────────────────────────────────────────────────┘
                           ↕
┌──────────────────────────────────────────────────────────┐
│  グラス HUD                                               │
│  [TWIN] Robot A: ACTIVE  Robot B: IDLE  Conv: RUNNING   │
└──────────────────────────────────────────────────────────┘
```

**実装:** Android（決定的シミュレーター・タイムトラベル・HUD）/ PC（Three.js 3Dビュー・BridgeServer）

---

### 04 Agent Commander

**複数のAIエージェントへの指示と、進行状況の把握を行うコマンドセンター。**

DataAnalyst・CodeReviewer・Orchestratorなど複数のエージェントがワークフローを並行して進める様子を、グラスとPCダッシュボードの両方でモニタリングします。高リスク操作のレビュー依頼が届いたらグラスのタップで承認・却下できます。

```
┌──────────────────────────────────────────────────────────┐
│  PC ダッシュボード                                        │
│                                                          │
│  ACTIVE SESSIONS                                         │
│  ┌────────────────────────────────────┐                  │
│  │ DataAnalyst   データ収集と前処理   │                  │
│  │ ████████░░░░  executing  65%       │                  │
│  ├────────────────────────────────────┤                  │
│  │ CodeReviewer  コードスキャン       │                  │
│  │ ██████████░░  reviewing  82%       │                  │
│  ├────────────────────────────────────┤                  │
│  │ Orchestrator  サブタスク分割       │                  │
│  │ ████░░░░░░░░  executing  33%       │                  │
│  └────────────────────────────────────┘                  │
│                                                          │
│  REVIEW REQUESTS                                         │
│  [HIGH] CodeReviewer: 高コスト操作の実行許可を要求       │
└──────────────────────────────────────────────────────────┘

グラス HUD:
  DataAnalyst  executing  65%
  CodeReviewer reviewing  82%
  [HIGH] レビュー要求あり  TAP:承認  DOUBLE:却下
```

**実装:** Android（セッション管理・レビューキュー・HUD）/ PC（イベント生成サーバー・ダッシュボード）

---

### 05 Projection Director

**グラスを掛けたまま、プロジェクターの四隅（コーナーピン）を現場で合わせ込む投影調整ツール。**

ホモグラフィー行列による射影変換をリアルタイム計算。グラスの頭の向きでコーナーを選択し、スワイプで微調整。PC側がThree.jsの投影ウィンドウと操作パネルを管理します。

```
┌──────────────────────────────────────────────────────────┐
│  PC 投影ウィンドウ（プロジェクター出力）                  │
│  ┌──────────────────────────────────────────────────┐   │
│  │                                                  │   │
│  │  ◆ ─────────────────────────────────── ◆       │   │
│  │  │                                     │        │   │
│  │  │     射影変換された映像コンテンツ     │        │   │
│  │  │                                     │        │   │
│  │  ◆ ─────────────────────────────────── ◆       │   │
│  └──────────────────────────────────────────────────┘   │
└──────────────────────────────────────────────────────────┘

グラス HUD:
  選択中: 右上コーナー ◆
  HEAD: 向きで選択
  SWIPE: ±1px 移動
  TAP: 確定
```

**実装:** Android（コーナーピン調整・HUD）/ PC（射影変換エンジン・Three.js投影ウィンドウ・操作パネル）

---

### 06 Urban Explorer

**街歩きに情報を重ね、都市の探索を広げるアプリ。**

Haversine距離計算で現在地から最寄りのPOI（駅・公園・博物館・ランドマーク等）を選択し、グラスのHUDに方向と距離を表示。PC側がPOIデータベースのコンソールとして動作します。

```
┌──────────────────────────────────────────────────────────┐
│  PC POI コンソール                                        │
│                                                          │
│  ┌──────────┐ ┌──────────┐ ┌──────────┐ ┌──────────┐  │
│  │  新宿駅  │ │代々木公園│ │東京都庁  │ │上野公園  │  │
│  │ station  │ │  park    │ │landmark  │ │  park    │  │
│  │ 35.6896  │ │ 35.6714  │ │ 35.6895  │ │ 35.7148  │  │
│  │139.7006  │ │139.6947  │ │139.6917  │ │139.7731  │  │
│  └──────────┘ └──────────┘ └──────────┘ └──────────┘  │
│                                                          │
│  （POI一覧。Androidから位置情報を受けると最寄りが選択される）│
└──────────────────────────────────────────────────────────┘

グラス HUD:
  📍 代々木公園  350m  ↗ 北東
  🏛 東京都庁    520m  ← 西
  TAP: 詳細  SWIPE: 次のPOI
```

**実装:** Android（Haversine距離計算・カテゴリフィルター・HUD）/ PC（POI配信サーバー・コンソール）

---

### 07 Hidden World

**グラスの装着者だけが秘密を見られる、2人用の非対称協力脱出ゲーム。**

PCのOperator画面が問題と正解を管理し、スマートフォンのDecoderがグラスに謎解きのヒントをARで表示。装着者と非装着者が異なる情報を持つ「非対称情報ゲーム」の研究作品です。

```
┌────────────────────┐         ┌─────────────────────────┐
│  PC Operator 画面  │         │  グラス HUD              │
│  （Three.js）      │         │  ┌─────────────────────┐│
│                    │         │  │ ??? ??? ??? ??? ??? ││
│  問題: "5文字の    │◄──────►│  │ ヒント: 東の方角    ││
│   動物の名前"      │  Bridge │  │ 残り時間: 3:42     ││
│                    │  Server │  │ TAP: ヒント使用    ││
│  正解: ○○○○○    │         │  └─────────────────────┘│
│  Decoder: 接続中  │         └─────────────────────────┘
│                    │
│  ヒント残り: 2/3   │         ┌──────────────────────────┐
└────────────────────┘         │  スマートフォン（Decoder）│
                               │  HUD表示制御              │
                               │  グラスに謎解きHINT送信  │
                               └──────────────────────────┘
```

**実装:** Android（Decoderアプリ・HUD）/ PC（問題生成サーバー・Operator Three.js画面・Decoder開発画面）

---

### 08 VJ Conductor

**身体の動きや操作で、リアルタイム映像を指揮するVJ作品。**

5シーン（STROBE・ZOOM・KALEIDOSCOPE・GLITCH・WAVE）をIMUのデータやジェスチャーで切り替え。PC側のWebGLステージがエフェクトをリアルタイムにレンダリングし、グラスのHUDにも現在のシーン情報を表示します。

```
┌──────────────────────────────────────────────────────────┐
│  PC WebGL ステージ                                        │
│                                                          │
│  [ NONE ][ STROBE ][ ZOOM ][ KALEIDOSCOPE ][ GLITCH ][ WAVE ]
│                                                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │                                                  │   │
│  │   〜〜〜〜〜〜〜〜〜〜  WAVE エフェクト           │   │
│  │  〜〜〜〜〜〜〜〜〜〜〜  intensity: 70%           │   │
│  │   〜〜〜〜〜〜〜〜〜〜  BPM: 120                 │   │
│  │  〜〜〜〜〜〜〜〜〜〜〜                           │   │
│  │   〜〜〜〜〜〜〜〜〜〜                            │   │
│  └──────────────────────────────────────────────────┘   │
└──────────────────────────────────────────────────────────┘

グラス HUD:
  SCENE: WAVE  BPM: 120  intensity: 70%
  TAP: 次シーン  DOUBLE: BPM同期
```

**実装:** Android（VJエンジン・IMUマッピング・タップテンポ・HUD）/ PC（WebGLエフェクトステージ・BridgeServer）

---

### 09 Signal Vision

**目に見えない信号状態を可視化する研究用作品。**

⚠️ **安全上の注意: 本作品は研究目的のみ。実交通制御との接続不可。横断指示等の行動指示を生成しません。**

3つの交差点シミュレーター（intersection_A/B/C）が位相をずらして動作し、フォルト注入（DROP・WRONG_ID・DELAY）で異常状態を再現。グラスのHUDには常に「RESEARCH / NOT FOR CROSSING」の安全ラベルを表示します。

```
┌──────────────────────────────────────────────────────────┐
│  PC 研究用モニター                                        │
│                                                          │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐    │
│  │intersection_A│ │intersection_B│ │intersection_C│    │
│  │   🔴 RED     │ │   🟢 GREEN   │ │   🟡 TRANS   │    │
│  │  22.3s 残    │ │   8.7s 残    │ │   1.2s 残    │    │
│  │  age: 0.9s   │ │  age: 1.1s   │ │  age: 0.8s   │    │
│  └──────────────┘ └──────────────┘ └──────────────┘    │
│                                                          │
│  フォルト注入:                                           │
│  [ NONE ] [ DROP ] [ WRONG_ID ] [ DELAY ]               │
└──────────────────────────────────────────────────────────┘

グラス HUD:
  ⚠ RESEARCH / NOT FOR CROSSING
  intersection_A: RED   22.3s
  intersection_B: GREEN  8.7s
```

**実装:** Android（SvEngine・フォルト注入・HUD）/ PC（3交差点シミュレーター・研究モニター・フォルト注入UI）

---

### 10 Sensor Fusion Lab

**複数のセンサー情報を統合し、その結果を観察、比較する実験環境。**

加速度・ジャイロ・磁気・気圧センサーを統合し、融合後の姿勢角（Roll/Pitch/Yaw）をグラスのHUDに表示。PC側ではリアルタイムのグラフダッシュボードで各センサー値の変化を可視化します。

```
┌──────────────────────────────────────────────────────────┐
│  PC センサーダッシュボード                                │
│                                                          │
│  ┌────────────┐ ┌────────────┐ ┌────────────┐           │
│  │  ACCEL X   │ │  ACCEL Z   │ │  GYRO X    │           │
│  │  -0.234    │ │   9.812    │ │   0.023    │           │
│  │  m/s²      │ │   m/s²     │ │   rad/s    │           │
│  │ ╱╲  ╱╲ ╱  │ │ ─────────  │ │  ╱╲╱╲ ╱╲  │           │
│  └────────────┘ └────────────┘ └────────────┘           │
│  ┌────────────┐ ┌────────────┐ ┌────────────┐           │
│  │   BARO     │ │   ROLL     │ │   PITCH    │           │
│  │  1013.2    │ │  -12.4°    │ │   8.1°     │           │
│  │   hPa      │ │            │ │            │           │
│  │ ─────────  │ │  ╲╱─╲╱─   │ │  ─╲╱──╲╱  │           │
│  └────────────┘ └────────────┘ └────────────┘           │
└──────────────────────────────────────────────────────────┘

グラス HUD:
  Roll: -12.4°  Pitch:  8.1°  Yaw: 234.5°
  Accel: 0.23  Gyro: 0.02  Baro: 1013.2hPa
```

**実装:** Android（SflEngine・校正・記録・HUD）/ PC（センサーシミュレーター・リアルタイムダッシュボード）

---

### 共通モジュール

| モジュール | 役割 |
| --- | --- |
| `shared/sabera-core` | SABERA SDK連携・HUD（`HudScene`/`HudText`/`HudScheduler`）・ジェスチャー |
| `shared/sabera-simulator` | 実機なしで動作確認するためのシミュレーター（`SimGlassTransport`） |
| `shared/communication/ts` | Node.js `BridgeServer` / ブラウザ `BrowserBridge` / OSC |

### 開発環境

```
Android: Kotlin 2.4 / AGP 9.4 / Jetpack Compose / compileSdk 37 / minSdk 31
PC:      Node.js ≥22 / TypeScript 7 / Vite 8 / Vitest 5 / Three.js 0.187
```

### 文書

- [MASTER_SPEC.md](MASTER_SPEC.md) — 正式仕様書
- [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) — 開発進捗
- [AGENTS.md](AGENTS.md) — AIエージェント向け共通指示

---

## English

A next-generation HMI research project built around SABERA smart glasses, real-time graphics, sensor fusion, AI agents, and external device integration. All 10 apps and PC-side bridge servers are implemented.

> **Current status:** All 10 Android apps (debug APK) and PC desktop apps are implemented (Linux build / unit tests passing). Real-device testing has not been performed.

---

### System Architecture

```
┌──────────────────────────────────────────────────┐
│          PC (Browser + Node.js)                  │
│  ┌──────────┐  WebSocket  ┌───────────────────┐  │
│  │Monitor UI│◄───────────►│  Bridge Server    │  │
│  │(Vite/TS) │             │(Node.js/TypeScript)│  │
│  └──────────┘             └────────┬──────────┘  │
└───────────────────────────────────│──────────────┘
                                    │ Wi-Fi / WebSocket
┌───────────────────────────────────│──────────────┐
│          Android Phone            │              │
│  ┌────────────────────┐           │              │
│  │  Android App       │◄──────────┘              │
│  │ (Kotlin + Compose) │   BridgeClient           │
│  └──────────┬─────────┘                          │
└─────────────│──────────────────────────────────-─┘
              │ SABERA SDK (Bluetooth / USB)
┌─────────────▼──────────────┐
│   SABERA Smart Glasses     │
│   HUD Overlay Display      │
└────────────────────────────┘
```

---

### App List

| No. | App | Domain | Port |
| --- | --- | --- | --- |
| 01 | [Machine Link](#01-machine-link-1) | Industrial IoT | 8701 |
| 02 | [Gesture Studio](#02-gesture-studio-1) | Gesture UI | 8704 |
| 03 | [Twin Operator](#03-twin-operator-1) | Digital Twin | 8706 |
| 04 | [Agent Commander](#04-agent-commander-1) | AI Agents | 8708 |
| 05 | [Projection Director](#05-projection-director-1) | Projection | 8703 |
| 06 | [Urban Explorer](#06-urban-explorer-1) | Urban AR | 8709 |
| 07 | [Hidden World](#07-hidden-world-1) | AR Game | 8702 |
| 08 | [VJ Conductor](#08-vj-conductor-1) | Live Visuals | 8707 |
| 09 | [Signal Vision](#09-signal-vision-1) | Research | 8710 |
| 10 | [Sensor Fusion Lab](#10-sensor-fusion-lab-1) | Sensors | 8705 |

---

### 01 Machine Link

**An HMI that links smart glasses to machines and external devices for real-time monitoring and control.**

Displays machine status (utilization, temperature, errors) on the HUD while keeping both hands free. The PC side acts as an authoritative server for a virtual production cell, streaming live data.

```
HUD Display:
  [MACHINE LINK]
  Equipment A  ● RUNNING  67%
  Equipment B  ● RUNNING  72%
  Equipment C  ⚠ ERROR
  TAP: detail  DOUBLE: reset
```

---

### 02 Gesture Studio

**A studio for creating, tuning, and testing gesture-based interactions.**

DTW (Dynamic Time Warping) gesture recognition with 6 presets + custom gestures. Recognition results drive a real-time particle visualizer on the PC side.

```
Gesture → Particle Color:
  TAP          → purple
  DOUBLE_TAP   → pink
  SWIPE_LEFT   → blue
  SWIPE_RIGHT  → green
  SWIPE_UP     → orange
  SWIPE_DOWN   → cyan
  HOLD         → yellow
```

---

### 03 Twin Operator

**An operator HMI for monitoring and controlling systems through their digital twins.**

Deterministic simulator with 8 entities and 4 scenarios. The PC side shows a live Three.js 3D twin view with an orbiting camera reflecting robot and conveyor motion in real time.

---

### 04 Agent Commander

**A command center for directing multiple AI agents and tracking their progress.**

Monitors DataAnalyst, CodeReviewer, and Orchestrator agents running workflows in parallel. High-risk operation review requests appear on the HUD and can be approved or rejected with a tap.

---

### 05 Projection Director

**A projection calibration tool for aligning a projector's four corners (corner-pin) on site while wearing the glasses.**

Real-time homography calculation. Head orientation selects corners; swipe adjusts position by ±1 px. The PC side manages the Three.js projection window and control panel.

---

### 06 Urban Explorer

**An app that enriches city exploration with contextual information.**

Haversine distance calculation selects the nearest POI (station, park, museum, landmark, etc.) from the current location and displays direction and distance on the HUD.

---

### 07 Hidden World

**A two-player asymmetric co-op escape game in which only the glasses wearer can see the secrets.**

The PC Operator screen manages puzzles and answers; the Android Decoder sends AR hints to the glasses HUD. A research piece exploring information asymmetry in cooperative games.

---

### 08 VJ Conductor

**A VJ work for conducting real-time visuals through movement and control input.**

Five scenes (STROBE, ZOOM, KALEIDOSCOPE, GLITCH, WAVE) switchable via IMU data or gestures. The PC WebGL stage renders effects in real time; the HUD shows the current scene.

---

### 09 Signal Vision

**A research work that visualizes otherwise invisible signal states.**

⚠️ **Safety notice: Research purposes only. No connection to real traffic systems. No crossing instructions are generated.**

Three intersection simulators (A/B/C) run with phase offsets. Fault injection (DROP, WRONG_ID, DELAY) reproduces abnormal conditions. The HUD always shows "RESEARCH / NOT FOR CROSSING".

---

### 10 Sensor Fusion Lab

**An experimental environment for fusing multiple sensor inputs and comparing the results.**

Fuses accelerometer, gyroscope, magnetometer, and barometer data into a unified orientation (Roll/Pitch/Yaw) displayed on the HUD. The PC dashboard shows real-time graphs of all sensor channels.

---

### Shared Modules

| Module | Role |
| --- | --- |
| `shared/sabera-core` | SABERA SDK integration, HUD (`HudScene`/`HudText`/`HudScheduler`), gestures |
| `shared/sabera-simulator` | Simulator for development without the device (`SimGlassTransport`) |
| `shared/communication/ts` | Node.js `BridgeServer` / browser `BrowserBridge` / OSC |

### Tech Stack

```
Android: Kotlin 2.4 / AGP 9.4 / Jetpack Compose / compileSdk 37 / minSdk 31
PC:      Node.js ≥22 / TypeScript 7 / Vite 8 / Vitest 5 / Three.js 0.187
```

### Documents

- [MASTER_SPEC.md](MASTER_SPEC.md) — Formal specification
- [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) — Development status
- [AGENTS.md](AGENTS.md) — Instructions for AI agents
