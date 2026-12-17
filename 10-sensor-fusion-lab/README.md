# 10 Sensor Fusion Lab / センサーフュージョンラボ

## 概要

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
| PC デスクトップ | 未実装 | Three.js で 3D 頭部モデル・波形・ヒストグラムを予定 |

## ビルド方法

```bash
cd android
ANDROID_HOME=/path/to/sdk ./gradlew :app:assembleDebug
```

---

## Overview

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
| PC desktop | Not implemented | Three.js 3D head model, waveform, histogram planned |

## Build

```bash
cd android
ANDROID_HOME=/path/to/sdk ./gradlew :app:assembleDebug
```
