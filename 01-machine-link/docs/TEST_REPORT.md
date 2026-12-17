# 2026-12-17 検証記録

- Windows。npm.cmd test で共通通信19、HUD 7、Machine Link 27件成功。npm.cmd run typecheck と npm.cmd run build 成功。
- Gradle testDebugUnitTest と :app:assembleDebug 成功。共有モジュールのJUnit XMLで60件。ライブラリを含む一括assembleDebugはオフラインでLint依存が不足し未完了。
- [デモ](DEMO.md)をAndroid 14 x86_64の一時AVDで2回完走。実WebSocket経由でconveyorの速度75%、IDLE → ARMED → RUNNING → FAULT → STOPPED → ARMED → RUNNING → STOPPEDをPC側で確認。
- 遅延した速度変更が離脱後に反映される問題、停止が遅延キューを待つ問題を再現し修正。HUDの切断時消去を含め回帰テスト成功。
- 未確認は3D画面とHUDの目視、全設備の連続搬送、30分耐久、実機の入力・表示・再接続。G4/G5未合格。
