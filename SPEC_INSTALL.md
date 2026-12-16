# 仕様書の導入と実装指示

このZIPの内容を既存 `sabera-hmi-lab` リポジトリのrootに展開してください。ZIPの内部はroot相対で、親フォルダを追加する必要はありません。`MASTER_SPEC.md` と各アプリの `SPEC.md` のみを新仕様で置き換えます。既存の仕様に独自修正がある場合はバックアップまたはGit差分で確認してから展開。README、AGENTS、CLAUDE、進捗、コードは上書きしません。

## Claude Code / Codexに渡す指示

現在のリポジトリをrootとして `MASTER_SPEC.md` と各アプリ配下の `SPEC.md` を読み込んでください。既存の AGENTS.md / CLAUDE.md と進捗を確認し、まず環境チェック・公式SDKのビルド・共有基盤の実装計画を作成してください。10本を独立したアプリとして開発し、最初は Machine Link、Hidden World、Projection Director を優先してください。機能、UI、演出、操作性、安全性の品質を妥協しないこと。実装・テスト・動作確認を行い、各アプリの品質ゲートを通過したものだけを完成と報告してください。外部機器、実データ、SDK等で未検証の項目は明示してください。Windowsが主環境です。今回は仕様書配置だけなら実装は開始せず、配置と差分確認のみを行ってください。

## 確認

```bash
git status --short
git diff --stat
```

差分を確認後、ユーザーの判断でコミット・Pushしてください。
