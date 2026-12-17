# 10 Sensor Fusion Lab / センサーフュージョンラボ

## 概要

![Sensor Fusion Lab — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**姿勢センサーの精度を研究する。** 頭部の動きから姿勢を推定し、校正・記録・波形の比較を行う。

**使い方:** 頭を動かす → センサー値を校正・記録 → HUDとグラフで変化を比較。

**PC:** 端末側で計測・校正。PC分析時に必要。

> 図は説明用の概念図です。画面キャプチャではなく、数値も表示例です。実機動作は未確認です。


SABERA グラスの IMU ストリームを受け取り、頭部姿勢を推定・校正・記録するデータ収集ツールです。  
スマートグラスのセンサー特性（サンプリング周波数・ドリフト・ラグ）を実測し、他のアプリのセンサーフュージョン改善に活用します。

**主な機能:**
- IMU ストリームのリアルタイム可視化（ヨー・ピッチ・ジャイロ波形）
- 静止校正（ジャイロバイアス測定・ドリフト率計測）
- IMU データの記録（バッファ最大 90,000 サンプル）
- PC へのリアルタイム転送（WebSocket ブリッジ経由、ポート 8705）
- シミュレーターモード（実機なしで動作確認可能）

## 動作確認状況

| 環境 | テスト | 備考 |
| --- | --- | --- |
| Linux（クラウド）| ユニットテスト 15 件・assembleDebug・lintDebug 通過 | シミュレーターのみ確認、実機未確認 |
| Android 実機 | 未確認 | SABERA グラス・SDK 1.2.1 |
| PC デスクトップ | 実装済み | センサーシミュレーター・波形ダッシュボード（Linuxビルド・テスト通過） |

## ビルド方法

```bash
cd android
ANDROID_HOME=/path/to/sdk ./gradlew :app:assembleDebug
```

---

## Overview

![Sensor Fusion Lab — PC, Android and SABERA HUD conceptual diagram](docs/overview.svg)

**Study motion-sensor performance.** Estimate head pose; calibrate, record and compare sensor traces.

**How it works:** Move head → Calibrate / record → Compare HUD and traces.

**PC:** Capture/calibration on Android; needed for PC analysis.

> Conceptual illustration with example values; not a screenshot. Real-device operation is unverified.


A data collection tool that receives the SABERA glass IMU stream, estimates head pose, calibrates, and records data.  
It measures the sensor characteristics of the smart glasses (sampling frequency, drift, lag) and feeds the results back into other apps' sensor fusion improvements.

**Key features:**
- Real-time IMU stream visualization (yaw, pitch, gyro waveforms)
- Static calibration (gyro bias estimation, drift rate measurement)
- IMU data recording (buffer up to 90,000 samples)
- Real-time transfer to PC (via WebSocket bridge, port 8705)
- Simulator mode (works without real hardware)

## Status

| Environment | Tests | Notes |
| --- | --- | --- |
| Linux (cloud) | 15 unit tests · assembleDebug · lintDebug pass | Simulator only, no real hardware |
| Android device | Not verified | SABERA glass · SDK 1.2.1 |
| PC desktop | Implemented | Sensor simulator and waveform dashboard (Linux build/tests passed) |

## Build

```bash
cd android
ANDROID_HOME=/path/to/sdk ./gradlew :app:assembleDebug
```
