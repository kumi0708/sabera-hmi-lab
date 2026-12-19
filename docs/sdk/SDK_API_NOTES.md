# SABERA SDK 1.2.1 API 確認メモ

### SABERAマイク（Hidden Worldの音声専用コース）

SDK 1.2.1 の CommandManager で startMicStreaming / stopMicStreaming を購読期間に合わせて呼ぶ。 [micAudio](https://sdk.sabera.glass/api/command-manager/mic-audio.html) は16 kHzモノラルのリトルエンディアンPCM16。[Android外部音声入力](https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_AUDIO_SOURCE) はAPI 33以上。未対応サービスが端末マイクを開く場合があるため、パイプの読み取りを確認してから結果を採用する。

本リポジトリのコードが使う SDK API の一覧と、その確認方法をまとめる。ここに無い API は使わない。

確認方法:
- **Doc**: 公式ドキュメント（`jig-SABERA/sabera-sdk` の `docs/`、https://sdk.sabera.glass/ と同内容）
- **Bin**: Gradle キャッシュの `sabera-app-core-release-api.jar` を `javap` で確認したシグネチャ
- **Sample**: 公式サンプル `samples/kmp` での使用例

## 接続（パッケージ `app.jigglass.glass` / `app.jigglass.ble`）

| API | シグネチャ | 確認 |
| --- | --- | --- |
| `getGlassManager` | `fun getGlassManager(context: Context): GlassManager`（同一プロセスで同一インスタンス） | Doc, Bin, Sample |
| `GlassManager.connectedDevice` | `StateFlow<GlassClient?>` | Doc, Bin |
| `GlassManager.isConnecting` | `StateFlow<Boolean>` | Doc, Bin |
| `GlassManager.isConnectionPaused` | `StateFlow<Boolean>` | Bin |
| `GlassManager.hasLastConnectedDevice` / `lastConnectedDevice` | `Boolean` / `GlassClient?` | Doc, Bin |
| `GlassManager.connect` / `disconnect` / `reconnect` | `suspend fun (GlassClient)` | Doc, Bin（`reconnect` は Bin のみ） |
| `GlassManager.pauseConnection` / `resumeConnection` | `suspend fun pauseConnection(GlassClient): Boolean` / `suspend fun resumeConnection(): Boolean` | Doc, Bin |
| `GlassManager.showAutomaticSelectionDialog` | `suspend fun (context: Context /* Activity */): GlassClient?` | Doc, Bin |
| `SdkActivityHost.showBleDeviceSelectionDialog` | `var ((Context, (String?) -> Unit) -> Unit)?`、Activity 破棄時に null に戻す | Doc, Sample |
| `BleDeviceSelector(activity).showDialog(scope, singleTarget, callback)` / `onActivityResult(...)` | Doc の表のとおり | Doc, Sample |
| `BleCompanionDeviceService.connectToLastDevice(context)` | 前回登録したグラスへの接続を依頼 | Doc, Sample |
| `GlassesSDK.setDevicePersistence(SdkDevicePersistence)` / `setLogger` / `setProd` | サンプルの Application で使用 | Sample |
| `GlassClient.connected` / `deviceName` / `deviceIdentifier` / `createCommandManager()` / `cancelPendingPackets()` | Doc の表のとおり | Doc, Bin |

## コマンド（`CommandManager`）

| API | シグネチャ | 確認 |
| --- | --- | --- |
| `connected` | `StateFlow<Boolean>`。未接続中の送信メソッドは何も送らない | Doc, Bin |
| `gestureEvents` | `SharedFlow<GestureType>`。`GestureType` = `SINGLE_TAP` / `DOUBLE_TAP` / `HOLD` | Doc, Bin |
| `imuData` | `SharedFlow<CommandManager.ImuData>` | Doc, Bin |
| `ImuData` | `timestampMs: Long`, `accelX/Y/ZMilliG: Int`, `gyroX/Y/ZDps: Float`, `pitchDegrees: Float`, `yawDegrees: Float` | Bin, Sample |
| `imuDataStarted` | `StateFlow<Boolean>` | Doc, Bin |
| `startImuData()` / `stopImuData()` | 切断でグラス側の送信は止まる。再接続後に再度呼ぶ | Doc, Bin |
| `sendCanvas(elements)` | キャンバスを開き、画像とテキストを消して新しいテキストを配置 | Doc, Bin |
| `sendCanvasElements(elements)` | 部分更新。本文が空の要素はその id を消す | Doc, Bin |
| `CanvasElement(id, x, y, width, height, text)` | 全て `Int`、`text: String` | Doc, Bin |
| `sendCanvasImage(id, x, y, width, height, grayscale: ByteArray)` | 1画素1バイト、行優先、SDK が 3bit 量子化と RLE を行う | Doc, Bin |
| `removeCanvasImage(id)` / `clearCanvas()` / `closeCanvas()` | Doc のとおり | Doc, Bin |
| `startCanvasAnimation(x, y, width, height, intervalMs)` / `sendCanvasAnimationFrame(width, height, grayscale)` / `stopCanvasAnimation()` | Doc のとおり | Doc, Bin |
| `enterHomePage()` | 表示終了時に呼ぶ | Doc, Bin |
| `batteryLevel` | `StateFlow<Int?>` | Doc, Bin |
| `requestSystemStatus()` | 内容は未確認 | Bin |

## 制約（文書から引用要約、実機未確認）

- キャンバス 576×360、左上原点。テキストと画像はそれぞれ id 0〜7。テキストは画像の手前。
- **テキストは1パケットで送る。表示制御とテキスト要素のペイロード合計は190バイトまで**。テキスト要素1つあたり 12 バイト（TLVヘッダー3 + 固定部9）＋本文UTF-8。1要素の本文上限は178バイト、全消去を伴う場合は173バイト。日本語は概ね1文字3バイト。
- 本文は矩形内に左揃えで折り返し、はみ出しは表示しない。**文字サイズ・色・輝度を指定する手段は SDK に無い**（文字の実寸は未確認。実機で測定する）。
- 画像は 3bit（8階調）。画像バッファ上限: 配置済み画像の `幅×高さ×2` ＋受信中データで 380,000 バイト。
- アニメーションは静止画像を消す。静止画像を送るとアニメーションは止まる。ナビとバッファを共有する。
- 送信メソッドは SDK キューに積んで戻る。**グラスが受け取ったか・表示したかは分からない**。`GlassClient.sendCommandAndAwaitWrite` は書き込み完了のみで表示完了ではない。
- IMU はグラスの送信キューが詰まるとサンプルを捨てる。順序と間隔は `timestampMs` で扱う。サンプル周期は**未確認**。
- ダブルタップは前回から 400ms 以内の通知を抑制（api-history 1.1.4）。

## 本プロジェクトの独自設計との境界

`GlassTransport`、`HudScene`、`InputEvent`、`CanvasPacketPlanner` などは本プロジェクトの独自設計で、SDK の名前ではない。SDK を直接呼ぶのは `shared/sabera-core` の `SdkGlassTransport` だけに限定する。
