# PC 連携プロトコル v1

MASTER_SPEC 5.2 をもとにした本プロジェクト独自のプロトコル。実装は `shared/communication/android`（Kotlin クライアント）と `shared/communication/ts`（TypeScript サーバー / ブラウザクライアント）。両者は同じ契約テストのフィクスチャ（`shared/communication/fixtures/*.json`）で検証する。

## エンベロープ

```json
{"v":1,"sessionId":"s-…","seq":42,"id":"uuid","type":"state.snapshot","source":"desktop","sentAtMs":1234,"payload":{}}
```

| フィールド | 規則 |
| --- | --- |
| `v` | 常に 1。違えば `error(SCHEMA)` |
| `sessionId` | サーバーが接続ごとに発行。`hello` 前のクライアント送信は空文字 |
| `seq` | 送信側ごと・接続ごとに 1 から単調増加。受信側は `seq` が戻ったメッセージを捨てる |
| `id` | メッセージの一意 ID。受信側は直近 1024 件で重複を捨てる |
| `source` | `android` / `desktop` / `browser` など |
| `sentAtMs` | 送信側の単調時刻。**異なる端末間で比較しない**（RTT は同じ端末の時刻で測る） |

## 共通メッセージ

| type | 方向 | payload |
| --- | --- | --- |
| `hello` | C→S | `protocol`, `appId`, `role`, `clientName`, `pairingCode?`, `token?` |
| `hello` | S→C | `accepted`, `sessionId`, `token`, `role`, `serverName`, `heartbeatMs`, `staleMs` |
| `heartbeat` | 双方向 | C→S: `{}`、S→C: `{ackId}`（受け取った heartbeat の id。RTT 計測用） |
| `state.snapshot` | S→C | アプリ固有の状態（役割ごとに内容を分ける） |
| `command.request` | C→S | `commandId`, `action`, `expectedRevision?`, `expiresInMs?`, アプリ固有の引数 |
| `command.result` | S→C | `commandId`, `accepted`, `reason?`, `appliedRevision?` |
| `error` | S→C | `code`, `message` |

アプリ固有の型（`machine.command` など）は `command.request` と同じ規則に従う。

## 認証とペアリング

1. サーバーは `127.0.0.1` だけで待ち受ける。起動時に6桁のペアリングコード（有効120秒・一回限り）を画面とコンソールに出す。
2. クライアントは `hello` に `pairingCode` を入れる。正しければサーバーはセッショントークン（256bit 乱数）を返す。
3. 再接続はトークンで行う。トークンはサーバープロセスの生存中のみ有効（再起動でペアリングし直し）。
4. ブラウザ UI はサーバーが表示する URL の `#token=` からトークンを得る（フラグメントはサーバーに送られない）。
5. 失敗時の `error.code`: `PAIRING_REQUIRED`, `PAIRING_INVALID`, `PAIRING_EXPIRED`, `TOKEN_INVALID`, `APP_MISMATCH`, `ROLE_DENIED`, `SCHEMA`, `RATE_LIMITED`。誤ったコードは 5 回で 60 秒ロックする。

## 命令の安全規則

- 命令には `commandId` を付ける。サーバーは同じ `commandId` を二度実行せず、前回の結果を返す。
- 期待 revision が現在と違う、期限切れ、無効状態の命令は `accepted=false` と理由を返す。
- 接続が切れたら、クライアントは未確定の命令を **LOST** にし、再送しない（冪等性が明示されたものを除く）。
- サーバーは別セッション（古い接続）の命令を破棄する。

## 心拍と stale

- 既定: 心拍 1000ms、3000ms 無受信で stale。アプリの安全要件が短い場合はサーバーの `hello` で上書きする（例: Machine Link は 100ms / 500ms）。
- stale になったクライアントは接続を閉じて再接続する。サーバーは stale なクライアントのアーム状態などを解除する。
