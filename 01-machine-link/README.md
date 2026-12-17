# Machine Link

## 日本語

開発中。PC上の搬送コンベア、回転台、検査ゲートを操作する仮想設備デモです。SABERA実機には未接続です。

1. リポジトリ直下で `npm.cmd start -w 01-machine-link/desktop` を実行し、端末に表示された監視画面URLを開きます。URLとコードは共有しないでください。
2. PCだけで試す場合は別端末で `npm.cmd run fake-operator -w 01-machine-link/desktop -- CODE` を実行します。CODEを画面のコードに置き換えると3設備が自動で始動します。終了はCtrl+Cです。
3. 手動操作する場合は自動操作を終了し、[デモ手順](docs/DEMO.md)でAndroidを接続します。

[仕様](SPEC.md) · [検証記録](docs/TEST_REPORT.md)

## English

In development. Control a virtual conveyor, turntable and inspection gate on a PC. No SABERA hardware connection has been verified.

1. Run `npm.cmd start -w 01-machine-link/desktop` from the repository root. Open the printed console URL. Keep the URL and pairing code private.
2. For a PC-only run, use a second terminal to run `npm.cmd run fake-operator -w 01-machine-link/desktop -- CODE` with the displayed code. This starts all three virtual machines automatically. Press Ctrl+C to quit.
3. For manual control, stop the automatic operator and connect Android following the [demo guide](docs/DEMO.md).

[Specification](SPEC.md) · [Test report](docs/TEST_REPORT.md)
