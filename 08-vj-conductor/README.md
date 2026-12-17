# 08 VJ Conductor

## 概要

![VJ Conductor — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**頭の動きでライブ映像を演出する。** 頭の動きやタップでPCの映像パラメータを変える。映像の出力はPCが担当する。

**使い方:** 頭を動かす・タップ → スマホで感度を調整 → PC映像とHUDに反映。

**PC:** 必須（映像レンダリング）。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


SABERAスマートグラスのIMU（慣性計測）と音楽BPMを連携して、リアルタイムVJ映像演出を制御するAndroidアプリです。頭の動きをビジュアルパラメータにマッピングし、ジェスチャーでシーンを切り替えます。

## 機能

- **IMU入力マッピング**: ヨー → 強度、ピッチ → 速度、ロール → 色相シフト。デッドゾーン（±5°）とEMAスムージングで安定した操作感を実現
- **5つのビジュアルシーン**: パーティクル・リップル・トンネル・フルイド・ドットグリッド（PC側で映像を出力）
- **ジェスチャー操作**: タップでシーン切り替え、ダブルタップで次シーンキュー、ホールドで入力ロック切り替え
- **タップテンポBPM**: ボタンタップでBPMを自動計算（40〜300 BPM）、スライダーでの手動設定も可能
- **HUD表示**: ステータス・シーン番号・BPM・パラメータゲージ・次シーン・ビートカウントをグラスに表示
- **PC連携**: WebSocketブリッジ経由で `vj.control` / `vj.trigger` / `vj.state` メッセージを送受信（ポート: 8707）

## アーキテクチャ

```
VjViewModel → VjController → VjEngine (ドメイン)
                           → HudScheduler → SABERA グラス
                           → BridgeClient  → PC サーバー
```

## セットアップ

### ビルド

```bash
cd android
ANDROID_HOME=/opt/android-sdk ./gradlew assembleDebug
```

### PC サーバー

PC側のVJソフトウェア（実装済み）とポート8707で接続します。`vj.control` メッセージでシーンパラメータを受信し、映像出力を制御してください。

## 動作確認状況

- ユニットテスト（JVM）: ✅ 20テスト全通過
- `assembleDebug`: ✅ ビルド成功
- `lintDebug`: ✅ エラーなし
- シミュレーター接続: 未確認（実機なし）
- 実機確認: 未実施

---

## Overview

![VJ Conductor — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Control live visuals with head motion.** Map head motion and taps to visual parameters; the PC renders the output.

**How it works:** Move head / tap → Tune mapping → Watch stage and HUD.

**PC:** Required — visual rendering.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


An Android app for SABERA smart glasses that maps IMU (inertial measurement) and music BPM to real-time VJ visual performance control. Head movements are mapped to visual parameters, and gestures switch scenes.

## Features

- **IMU input mapping**: Yaw → intensity, pitch → speed, roll → color shift. Deadzone (±5°) and EMA smoothing for stable control
- **5 visual scenes**: Particles, ripple, tunnel, fluid, dot grid (rendered on PC)
- **Gesture control**: Tap to transition, double tap to cue next scene, hold to toggle input lock
- **Tap tempo BPM**: Auto-calculate BPM from button taps (40–300 BPM), manual slider also available
- **HUD display**: Status, scene number, BPM, parameter gauges, next scene, and beat count on glasses
- **PC link**: Sends/receives `vj.control` / `vj.trigger` / `vj.state` messages via WebSocket bridge (port: 8707)

## Architecture

```
VjViewModel → VjController → VjEngine (domain)
                           → HudScheduler → SABERA glasses
                           → BridgeClient  → PC server
```

## Setup

### Build

```bash
cd android
ANDROID_HOME=/opt/android-sdk ./gradlew assembleDebug
```

### PC Server

Connect PC-side VJ software (implemented) on port 8707. Receive `vj.control` messages with scene parameters to control visual output.

## Verification Status

- Unit tests (JVM): ✅ 20 tests all passing
- `assembleDebug`: ✅ Build succeeded
- `lintDebug`: ✅ No errors
- Simulator connection: Unverified (no device)
- Real device: Not tested
