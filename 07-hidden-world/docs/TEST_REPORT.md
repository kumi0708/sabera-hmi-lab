# Hidden World テスト結果

実施日: 2026-12-16。シミュレーターと実機の結果を区別して記録する。未実施の項目は PASS にしない。

## 実施環境

| 区分 | 環境 |
| --- | --- |
| PC 側 | Linux クラウド環境、Node.js 22、Chromium（Playwright） |
| Android アプリ | Linux クラウド環境、OpenJDK 21、Android SDK Platform 37.1 / Build Tools 37.0.0、Gradle Wrapper 9.8.0、AGP 9.4.0。Windows 開発機でのビルドは未実施 |
| 実機（SABERA） | **未実施** |

## 結果

| 対象 | 内容 | 結果 |
| --- | --- | --- |
| 問題の生成 | `puzzles.test.ts`。seed 100 個 × 難易度 3 × 練習と 3 ステージで、全問に解が存在し（検証関数と正解操作列の両方）、同じ seed で同じ問題。配線は 95% 以上で似た盤が並び、通路は直進で解けず危険区画 25% 以上、周波数は該当行が 1 つだけ | PASS |
| ゲーム進行 | `game.test.ts`。練習→3 ステージ→脱出（ランク S、seed は結果画面まで非公開）、誤操作 −10 秒と時間切れ、同じ／新しい seed での再挑戦、切断で一時停止し 3 秒の秒読みで再開（秒読み中は時間を減らさない）、古い問題・revision 不一致・役割違い・形式不正の拒否、ヒント上限（hard は 1 回） | PASS |
| 情報分離（通信） | `server.test.ts`。実際の WebSocket で 1 ゲーム通して、Operator が受け取った全メッセージに `privatePayload`・接続順・危険区画・帯域・ヒント文が含まれない。Decoder は制御を送れず、Operator はヒントを使えない。同じ commandId は 1 回だけ実行。Decoder の再接続で秘密を再送 | PASS |
| 情報分離（配布物） | `bundle.test.ts`。Operator 画面のビルド成果物に問題生成器・秘密の項目・Decoder 用 HUD のコードが含まれない | PASS |
| HUD（TS） | `decoder-hud.test.ts`。実際のゲーム進行から作った 88 ケース（全難易度・全ページ・ヒント・一時停止・結果）で、id 重複なし・安全余白内・本文 173 バイト以下・推定フォントで行あふれなし | PASS（推定フォント） |
| PC 画面 | 1920×1080 / 1366×768 で開発モード（`npm run solo`）を通しプレイ。ロビー→練習→誤操作→3 ステージ→脱出（ランク S）、表示崩れ・コンソールエラーなし。連打時の revision 不一致を操作キューで解消 | PASS（ブラウザ確認） |
| Android 契約 | `HiddenProtocolTest` 7 件。公開状態・秘密・結果の解釈、不正な phase/難易度/種類・役割違い・範囲外ページの破棄、操作に expectedRevision を付けない、連続タップのページ起点、時間切れと切断で再送しない | PASS（JVM） |
| HUD（Kotlin） | `HiddenHudTest` 5 件。TS と同じフィクスチャ 88 ケースで出力が完全一致、全ケースで `HudValidator` のエラー 0、幅の切り詰め、ヒントの優先順位、グラス入力の割り当て | PASS（JVM、推定フォント） |
| 制御の結合 | `DecoderControllerTest` 6 件。偽の PC と `SimGlassTransport` を使い、decoder としてのペアリング、グラスのタップ/2 回タップ/長押し、PC の結果によるページ表示、ヒントの拒否理由、未接続・ロビーで送らない、秘密を PC に送り返さない（hello・心拍・操作以外を送らない）、切断で未接続表示 | PASS（JVM、シミュレーター） |
| Android ビルド | `:app:assembleDebug` で debug APK を作成。`:app:lintDebug` は指摘 0 件 | PASS（Linux） |
| PC サーバーとの結合 | `PcServerIntegrationTest`。実際の PC サーバー（`npm start`、開発モードではない）に、テスト内の Operator がコンソールトークンで、Decoder がそのペアリングコードで接続。Decoder の秘密から正解を求めて練習→3 ステージを解き、脱出（3/3、誤操作 0、ヒント 1）。ページ切替と合図が Operator に届き、Operator の全受信に秘密の項目なし、Decoder が組み立てた全 HUD で検証エラー 0。3 回連続で成功 | PASS（JVM、ループバック） |

Decoder 操作の応答（JVM・ループバック、BLE 区間を含まない、n=3 × 3 回）: p50 2ms / p95 2〜4ms。スマホ実機の値ではない。

## 未実施

- Windows 開発機でのビルド（Linux でのみ確認）
- 端末へのインストールと画面の動作確認（このクラウド環境は KVM が無くエミュレーターを起動できない）
- 実機での接続・再接続、HUD の可読性（特に全角記号の地図と等幅表示）、入力の誤認識、表示遅延
- 2 人での本編プレイ（6〜10 分）による難易度とヒント数の調整
- スマホの画面消灯中・バックグラウンドでの通信維持（フォアグラウンドサービスは未実装。アプリはプレイ中に画面を点けたままにする）
