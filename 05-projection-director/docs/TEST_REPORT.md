# Projection Director テスト結果

実施日: 2026-12-16。シミュレーターと実機の結果を区別して記録する。未実施の項目は PASS にしない。

## 実施環境

| 区分 | 環境 |
| --- | --- |
| PC 側 | Linux クラウド環境、Node.js 22、Chromium（Playwright、WebGL は SwiftShader のソフトウェア描画） |
| Android アプリ | Linux クラウド環境、OpenJDK 21、Android SDK Platform 37.1 / Build Tools 37.0.0、Gradle Wrapper 9.8.0、AGP 9.4.0。Windows 開発機でのビルドは未実施 |
| 実機（SABERA） | **未実施** |
| プロジェクター | **未実施**（2 画面目・実際の投影面での確認なし） |

## 受け入れ条件（SPEC.md）との対応

| 条件 | 確認方法 | 結果 |
| --- | --- | --- |
| 恒等・台形・極端な凸形で四隅の誤差 1px 以下 | `homography.test.ts`。順変換と逆変換の両方で四隅の誤差 < 1px（実測は 1e-6px 未満）、ランダムな正しい形 1000 個でも同様 | PASS |
| 不正形状 100 個で落ちない | `homography.test.ts`（検証関数に 100 個）と `director.test.ts`（調整要求として 100 個）。例外なし・すべて拒否・直前の形を保つ | PASS |
| 10 回の調整を undo/redo で再現 | `director.test.ts`（PC 単体）と `PcServerIntegrationTest`（Android から実サーバーへ 10 回調整 → undo 10 回で元の形 → redo 10 回で調整後の形） | PASS |
| プリセットを誤解像度で適用しない | `director.test.ts`（RESOLUTION_MISMATCH）、`ProjectionProtocolTest`（別解像度は適用候補に出さない）、`PcServerIntegrationTest`（720p で 1080p のプリセットを送ると拒否され、状態のリビジョンが変わらない） | PASS |
| 未接続時に調整を適用しない | `DirectorControllerTest`（切断後は送信しない）、`PcServerIntegrationTest`（切断後に移動を要求しても PC の四隅が変わらない） | PASS |

## 結果

| 対象 | 内容 | 結果 |
| --- | --- | --- |
| 射影変換 | `homography.test.ts` 10 件。上記に加え、恒等で単位行列、中心が対角線の交点、退化した点で行列なしまたは逆行列なし、拒否理由の判定（範囲外・交差・凹み・小さすぎ・辺が短すぎ・NaN） | PASS |
| 調整の権威 | `director.test.ts` 11 件。連続入力のまとめ（同じ頂点・0.8 秒）、リビジョン不一致・ロック中の拒否、増分の解像度比例（1080p 8px・4K 16px・720p 5px）、映像パラメータとシーンの undo、解像度変更で比率を保って移す、同名プリセットの上書き、操作パネル専用の操作、JSON の書き出しと読み込み（不正なプリセットは捨てる） | PASS |
| 通信 | `server.test.ts` 4 件。実際の WebSocket で、状態を全員に配信、投影ウィンドウは表示サイズの報告と暗転だけ送れる、ペアリングコードは操作パネルにだけ届く、同じ commandId は 1 回だけ実行、形式不正の拒否、切断→トークンで再接続、プリセットのファイル保存と書き出しの宛先 | PASS |
| PC 画面 | 操作パネル 1920×1080 / 1366×768 と投影ウィンドウ 1280×720 を同時に開き、頂点のドラッグ、数字キーと矢印キー、Ctrl+Z / Ctrl+Y、プリセット保存、4 シーンの切替、編集ロック（ハンドルと輪郭が消え、操作が無効）、暗転のフェードを確認。プレビューと投影ウィンドウのワープが一致。コンソールエラーなし（SwiftShader の性能警告のみ） | PASS（ブラウザ確認） |
| Android 契約 | `ProjectionProtocolTest` 5 件。PC の `ProjectionDirector` が実際に作った JSON（`test/resources/pd-state-sample.json`）を読める、拒否結果の解釈、形式不正の破棄、送信 payload が PC の検証（整数・文字列）に合う、パラメータ範囲とシーン名の一致 | PASS（JVM） |
| HUD | `ProjectionHudTest` 4 件。上段・中央・下段の文言、ロック・暗転・切断・頭で移動中の表示、略図の選択頂点の位置と切断時の減光、5 解像度 × ランダムな形（範囲外への張り出しを含む）300 ケースで `HudValidator` のエラー 0・本文 173 バイト以下 | PASS（JVM、推定フォント） |
| 頭の向き | `HeadNudgeTest` 4 件。デッドゾーン、傾きに比例した速度、合成速度の上限と解像度比例、反転設定、サンプル欠落時の時間差の上限 | PASS（JVM） |
| 制御 | `DirectorControllerTest` 7 件。偽の PC と `SimGlassTransport` を使い、director としてのペアリング、応答待ちの間の移動をまとめて新しいリビジョンで送る、出力の 1/4 ずつの分割送信、不正な形の拒否で溜めた移動を捨てる、ロック中・切断中に送らない、グラスのタップ/ダブルタップ/長押し、仮想の頭を右へ 20° 向けると右へだけ動き最大速度と送信間隔を守る、確定後・PC 切断時に頭の調整が止まる | PASS（JVM、シミュレーター） |
| Android ビルド | `:app:assembleDebug` で debug APK を作成。`:app:lintDebug` は指摘 0 件 | PASS（Linux） |
| PC サーバーとの結合 | `PcServerIntegrationTest`。実際の PC サーバー（`npm start`、一時的なプリセットファイル）に、テスト内の操作パネルがコンソールトークンで、調整アプリがそのペアリングコードで接続。10 回の調整と undo/redo の再現、ロック中は送らない、解像度違いのプリセットの拒否、切断中に適用されない、組み立てた全 HUD（39 フレーム）で検証エラー 0。3 回連続で成功 | PASS（JVM、ループバック） |

調整の応答（JVM・ループバック、BLE 区間を含まない、n=10 × 3 回）: p50 2ms / 最大 7〜8ms。スマホ実機の値ではない。

## 未実施

- Windows 開発機でのビルド（Linux でのみ確認）
- 端末へのインストールと Android 画面の動作確認（このクラウド環境は KVM が無くエミュレーターを起動できない）
- 実機での接続・再接続、HUD の可読性（略図の線の太さ・明るさ）、タッチ入力の誤認識、表示遅延
- 実機でのヨー・ピッチの符号と、頭で移動のデッドゾーン・速度の妥当性（設定値は仮）
- 実際のプロジェクターでの投影、2 画面目への自動配置（Window Management API）、GPU での描画性能（確認は SwiftShader のみ）
- スマホの画面消灯中・バックグラウンドでの通信維持（フォアグラウンドサービスは未実装。アプリは接続中に画面を点けたままにする）
