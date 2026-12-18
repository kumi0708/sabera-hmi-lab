# デモ当日 手順書

> このドキュメントは当日の操作手順に特化しています。セットアップ・トラブルシュートは末尾の「困ったとき」を参照。

---

## 事前チェックリスト（前日まで）

- [ ] PC に Android Studio / JDK 17 がインストール済み
- [ ] `tools\android\doctor.cmd` が緑（全項目 OK）
- [ ] このリポジトリを `C:\dev\sabera-hmi-lab` のような**短いパス**にクローン済み
- [ ] ブランチを `main` に切り替え済み
- [ ] Android スマートフォンで USB デバッグをオン済み
- [ ] USBデータケーブルを用意し、`adb devices` で対象を確認済み
- [ ] SABERA グラス充電済み（SABERAアプリとの接続確認は SABERA 側の手順に従う）
- [ ] Node.js 22 以上がインストール済み（`node -v` で確認）

---

## デモ当日 — ステップ 0: 最新コードを取り込む

```powershell
cd C:\dev\sabera-hmi-lab
git pull
```

---

## デモ当日 — ステップ 1: Android アプリを全台インストール

PowerShell を管理者権限で開き、以下を順に実行します。
USB で Android を接続した状態で行ってください。

```powershell
cd C:\dev\sabera-hmi-lab

tools\android\deploy.cmd 01    # Machine Link
tools\android\deploy.cmd 02    # Gesture Studio
tools\android\deploy.cmd 03    # Twin Operator
tools\android\deploy.cmd 04    # Agent Commander
tools\android\deploy.cmd 05    # Projection Director
tools\android\deploy.cmd 06    # Urban Explorer
tools\android\deploy.cmd 07    # Hidden World
tools\android\deploy.cmd 08    # VJ Conductor
tools\android\deploy.cmd 09    # Signal Vision
tools\android\deploy.cmd 10    # Sensor Fusion Lab
```

各コマンドが「SUCCESS」で終わればOK。エラーが出たら → [困ったとき: インストールエラー](#インストールエラー)

> **時間短縮:** 動かすアプリだけインストールすれば十分です。

---

## ステップ 2: PC サーバーを起動する

デモするアプリに応じてターミナルを開き、それぞれのサーバーを起動します。
**サーバーを起動してから** Android アプリを開いてください。

| アプリ | コマンド | ポート |
|--------|----------|--------|
| 01 Machine Link | `npm.cmd start -w 01-machine-link/desktop` | 8701 |
| 02 Gesture Studio | `npm.cmd start -w 02-gesture-studio/desktop` | 8704 |
| 03 Twin Operator | `npm.cmd start -w 03-twin-operator/desktop` | 8706 |
| 04 Agent Commander | `npm.cmd start -w 04-agent-commander/desktop` | 8708 |
| 05 Projection Director | `npm.cmd start -w 05-projection-director/desktop` | 8703 |
| 06 Urban Explorer | `npm.cmd start -w 06-urban-explorer/desktop` | 8709 |
| 07 Hidden World | `npm.cmd start -w 07-hidden-world/desktop` | 8702 |
| 08 VJ Conductor | `npm.cmd start -w 08-vj-conductor/desktop` | 8707 |
| 09 Signal Vision | `npm.cmd start -w 09-signal-vision/desktop` | 8710 |
| 10 Sensor Fusion Lab | `npm.cmd start -w 10-sensor-fusion-lab/desktop` | 8705 |

リポジトリ直下で実行してください。起動後、端末に表示された `#token=` を含むURL全体をブラウザーで開きます。URLとペアリングコードを共有・配信しないでください。

---

## ステップ 3: Android ↔ PC を接続する

`deploy.cmd` は `adb reverse` を設定します。USB接続を維持し、`adb reverse --list` で対象ポートを確認します。接続先は `127.0.0.1` です。

02・03・04・08・10は「接続」、06・09は「設定」で、PCに表示された6桁コードを入力し、ポート欄の下または横の接続ボタンを押します。01・05・07は各作品の接続画面からペアリングします。PC側の接続ログで確認してください。

---

## ステップ 4: SABERAグラスと接続する

SABERAグラスの接続手順は SABERA 公式ドキュメントに従ってください（未確認）。
Android アプリが SABERA グラスと接続できると、HUD 表示が開始されます。

---

## アプリ別 デモ操作手順

### 01 Machine Link — 生産セル監視

1. PC でブラウザを開く → 3D 生産セルが表示される
2. Android の **Connect タブ** → 接続
3. グラスに設備の稼働率・状態が HUD 表示される
4. Android の **Gesture タブ** で TAP → HUD が更新される

### 02 Gesture Studio — ジェスチャー認識

1. PC でブラウザを開く → ビジュアライザー待機中
2. Android の **Connect タブ** → 接続
3. Android の **Record タブ** でジェスチャーを録音（SWIPE, TAP など）
4. 認識結果が PC 画面にパーティクルで表示される

### 03 Twin Operator — 3D デジタルツイン

1. PC でブラウザを開く → Three.js 3D ビューが表示される
2. Android の **Connect タブ** → 接続
3. PC 画面でロボット・搬送機がリアルタイムに動く
4. グラスに状態サマリーが HUD 表示される

### 04 Agent Commander — AI エージェント監視

1. PC でブラウザを開く → エージェントダッシュボード
2. サーバー起動直後からエージェントのセッションが自動生成される
3. Android の **Connect タブ** → 接続
4. グラスにエージェント3本の進捗が HUD 表示される
5. レビュー依頼が届いたら TAP で承認、DOUBLE_TAP で却下

### 05 Projection Director — 投影コーナーピン調整

1. PC に **2 画面目**（プロジェクター出力）を接続
2. PC ブラウザを開く → 投影ウィンドウ（全画面にする）と操作パネル
3. Android の **Connect タブ** → 接続
4. グラスを掛けたまま投影面に向き、**HEAD** で調整コーナーを選択
5. **SWIPE** で ±1px 移動、**TAP** で確定
6. `UNDO / REDO` ボタンで変更を戻せる

### 06 Urban Explorer — 街歩きAR

1. PC でブラウザを開く → POI コンソール（東京周辺のサンプルPOI が表示される）
2. Android の **Connect タブ** → 接続
3. **NearbyTab** でカテゴリフィルター（駅・公園・博物館など）を試す
4. グラスに最寄り POI の名前・距離が HUD 表示される
5. **TAP** で次の POI に切り替え

### 07 Hidden World — 非対称 AR ゲーム

1. PC Operator 画面と Android Decoder 役の端末 2 台を用意
2. PC でブラウザを開く → Operator 画面（正解はDecoder側だけに表示）
3. Android の **Connect タブ** → 接続（Decoder として接続）
4. グラスにだけヒントが表示される状態で謎解きデモを実施
5. Android 操作者と PC 操作者で情報が異なることを見せる

### 08 VJ Conductor — リアルタイム VJ

1. PC でブラウザを開く（**全画面推奨**）→ Canvas ステージ
2. Android の **Connect タブ** → 接続
3. PC ブラウザのボタン（ZOOM / KALEIDOSCOPE / WAVE）でエフェクトを切り替えて見せる
4. Android の **Control タブ** で IMU 操作やシーン切り替えをデモ
5. グラスに現在シーン・BPM が HUD 表示される

### 09 Signal Vision — 信号研究モニター（研究用）

> ⚠️ 本作品は研究目的のみ。横断誘導・行動指示は含みません。

1. PC でブラウザを開く → 3交差点のリアルタイムモニター
2. サーバー起動直後から intersection_A/B/C が位相をずらして自動更新
3. Android の **Connect タブ** → 接続
4. グラスに「RESEARCH / NOT FOR CROSSING」ラベルと各交差点の状態が表示
5. PC 画面でフォルト注入（DROP / WRONG_ID / DELAY）を試す

### 10 Sensor Fusion Lab — センサーダッシュボード

1. PC でブラウザを開く → センサーグラフダッシュボード
2. Android の **Connect タブ** → 接続
3. Android を動かすとグラフがリアルタイムで動く（実機センサー）
4. グラスに Roll / Pitch / Yaw・加速度・気圧が HUD 表示される
5. **Calibrate タブ** でオフセット校正をデモ

---

## クイックリファレンス — ポート番号

| App | Port |
|-----|------|
| 01 Machine Link | 8701 |
| 02 Gesture Studio | 8704 |
| 03 Twin Operator | 8706 |
| 04 Agent Commander | 8708 |
| 05 Projection Director | 8703 |
| 06 Urban Explorer | 8709 |
| 07 Hidden World | 8702 |
| 08 VJ Conductor | 8707 |
| 09 Signal Vision | 8710 |
| 10 Sensor Fusion Lab | 8705 |

---

## 困ったとき

### インストールエラー

```powershell
# 環境チェック
tools\android\doctor.cmd

# SDK パッケージを追加してリトライ
tools\android\doctor.cmd -Fix
tools\android\deploy.cmd <番号>
```

### Android が PC サーバーに接続できない

1. PC でサーバーが起動しているか確認（ターミナルにエラーが出ていないか）
2. USB 接続の場合 — `deploy.cmd` を再実行（`adb reverse` を再設定）
3. コードの期限切れ・使用済みの場合はPCサーバーを再起動し、新しいURLとコードを使う。

### サーバーが起動しない（npm エラー）

```powershell
cd C:\dev\sabera-hmi-lab
npm install
cd <アプリ名>\desktop
npm run dev
```

### グラスに HUD が表示されない

- SABERA グラスと Android の接続状態を確認（SABERA アプリ側）
- Android アプリの接続状態が「Connected / Ready」になっているか確認
- グラスのアプリ一覧で当該アプリを選択しているか確認（未確認の手順）

### ポートが競合する（Address already in use）

```powershell
# 使用中のプロセスを確認・停止
netstat -ano | findstr :<ポート番号>
taskkill /PID <PID> /F
```

---

## デモ終了後

```powershell
# サーバーを停止
# 各ターミナルで Ctrl+C

# Android からアプリをアンインストールする場合
adb uninstall dev.saberahmilab.<アプリ名>
```

---

*最終更新: 2026-12-19 — 全10本のビルド・インストール・起動手順。実機での確認は未実施のため、当日に判明した手順の差異は適宜修正してください。*
