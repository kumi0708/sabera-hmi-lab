# SABERA SDK 採用版マトリクス

最終確認: 2026-12-16

## 採用版

| 項目 | 採用値 | 根拠 |
| --- | --- | --- |
| SDK | `jp.jig.sabera.app.sdk:sabera-app-core:1.2.1` | 公式 Getting Started、api-history の最新版 |
| Maven リポジトリ | `https://sdk.sabera.glass/maven`（認証不要） | Getting Started |
| Gradle | 9.8.0 | 公式サンプル `samples/kmp/gradle/wrapper/gradle-wrapper.properties` |
| Android Gradle Plugin | 9.4.0 | 公式サンプル `samples/kmp/build.gradle.kts` |
| Kotlin | 2.4.20 | 同上 |
| compileSdk | **37.1**（`release(37) { minorApiLevel = 1 }`） | SDK 1.2.1 の要件は 37 以上（Getting Started）。Compose BOM 2026.12.00 が 37.1 以上を要求するため 37.1 を採用。Platform 37.1 は AGP が自動導入した（2026-12-16） |
| minSdk | 31 | SDK AAR の `AndroidManifest.xml`（`uses-sdk minSdkVersion=31`）と公式サンプルで確認 |
| targetSdk | 36 | 公式サンプルの値 |
| Java ターゲット | 17 | 公式サンプル |
| ビルド用 JDK | Oracle JDK 21.0.1 | 開発機にインストール済み。サンプルのビルドに成功 |

## 公式サンプルのビルド結果（G0）

| 日付 | 対象 | コマンド | 結果 |
| --- | --- | --- | --- |
| 2026-12-16 | `jig-SABERA/sabera-sdk`（旧 `sabera-sdk-samples`、commit `bde6c7f`）の `samples/kmp` | `gradlew.bat :app:assembleDebug`（Windows 11、JDK 21） | **成功**（5分55秒、依存解決含む） |

- サンプルはリポジトリ外（作業用一時ディレクトリ）に clone してビルドした。本リポジトリには取り込んでいない（入れ子Git禁止のため）。
- `https://github.com/jig-SABERA/sabera-sdk-samples` は `jig-SABERA/sabera-sdk` と同一コミットを返す（リダイレクト）。
- 実機へのインストールと接続は**未実施**（実機なし）。G0 のうち「FW条件の記録」は下記のとおり文書上の確認のみ。

## ファームウェア条件（文書上の確認、実機未確認）

- IMU データ送信、分割レイアウト、自由配置キャンバス（テキスト・静止画像・動画）は `FEATURE_VERSION` 1.2.0 以上が必要（`docs/pages/index.md#対応ファームウェア`）。
- ホームレイアウト機能は `FEATURE_VERSION` 1.5.0 以上（api-history 1.2.0）。本プロジェクトでは未使用。
- 要件を満たさないグラスではコマンドが反映されない。**SDK からファームウェア版を取得する API は今回の調査範囲では未確認**。実機入手時に `requestSystemStatus()` の内容を確認する。

## ライセンス

- サンプル・ラッパーコード: Apache License 2.0。
- SDK 本体（AAR）: [SDK 利用規約](https://github.com/jig-SABERA/sabera-sdk-packages/blob/main/TERMS.md) が適用される。**規約本文は未読**。公開（G6）前に必ず確認する。
- 本リポジトリはサンプルコードを複製せず、公開ドキュメントとシグネチャに沿って独自に実装する。
