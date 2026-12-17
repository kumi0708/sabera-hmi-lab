# Projection Director デモ手順

[日本語](#日本語) | [English](#english)

## 日本語

5 分ほどで「グラスを掛けたまま、投影のゆがみを現場で直す」流れを見せる手順です。実機（SABERA）とプロジェクターでの確認はまだのため、ない場合はシミュレーターと 2 画面目のモニターで代用します。

### 準備

1. PC にプロジェクター（または 2 台目のモニター）をつなぎ、`05-projection-director/desktop` で `npm start` を実行します。
2. 表示された操作パネルの URL を Chrome / Edge で開き、「投影ウィンドウを開く」→ 投影ウィンドウをクリック → F キーで全画面にします。
3. 投影面に対してプロジェクターを少し斜めに置き、わざと台形にゆがませます。
4. スマホで調整アプリを開き、ペアリングコードを入力し、グラスの経路を選びます（実機がなければ「シミュレーター」→「仮想グラスに接続」）。
5. 明るい場所では投影の明るさを上げすぎないでください（既定 35%、上限 80%）。

### 見せる流れ

| 時間 | 操作 | 見どころ |
| --- | --- | --- |
| 0:00 | 投影はテスト格子。グラスの HUD を見せる | 上段 `PROJECTOR EDIT PC:OK`、略図に台形と選択頂点 |
| 0:30 | グラスをタップして頂点を選ぶ | HUD の `頂点 2 右上` と略図の白い四角が移る |
| 1:00 | 長押しで「頭で移動」→ 首を少し傾ける → 長押しで確定 | 頂点がゆっくり動き、格子の角が投影面の角に合う。正面に戻すと止まる（デッドゾーン） |
| 2:00 | ダブルタップで細（1px）→ スマホの D パッドで仕上げ | 格子の線が投影面の縁にそろう |
| 2:30 | 4 隅を合わせたら、色バー → 物理演算に切り替え | ワープしたまま映像が四角形に収まる |
| 3:00 | 操作パネルで「凹ませる」ほど頂点を動かしてみる | 拒否され、直前の形を保つ（グラスに `四角形が不正です`） |
| 3:30 | 編集ロック → プリセット保存 → 暗転 | ロック中は調整できない。暗転は 0.4 秒でフェード |
| 4:00 | スマホの USB を抜く（PC と切断） | 投影は最後の状態のまま、HUD は `PC 未接続: 調整停止`。操作パネルの B キーで暗転はできる |
| 4:30 | 再接続して、取り消し → やり直し | 履歴どおりに戻る |

### 注意

- 強い点滅は入れていません。物理演算は粒子がゆっくり循環するだけです。
- 頭の向きの符号は実機で未確認です。逆に動くときはスマホの「左右を反転」「上下を反転」を切り替えます。
- プリセットは解像度ごとです。別の解像度のプリセットは適用できません。

## English

A walk-through of about five minutes that shows how to fix a distorted projection on site while wearing the glasses. Real SABERA hardware and a real projector have not been verified yet; without them, use the simulator and a second monitor.

### Setup

1. Connect a projector (or a second monitor) to the PC and run `npm start` in `05-projection-director/desktop`.
2. Open the control panel URL in Chrome or Edge, press "投影ウィンドウを開く" (open projector window), click the projector window and press F for full screen.
3. Place the projector at a slight angle to the surface so the picture is keystoned on purpose.
4. Open the director app on the phone, enter the pairing code and choose the glasses route (without real glasses: "シミュレーター" then "仮想グラスに接続").
5. In a bright room, do not turn the projection brightness up too far (default 35%, maximum 80%).

### Flow

| Time | Action | What to point out |
| --- | --- | --- |
| 0:00 | Test grid on the projector. Show the glasses HUD | `PROJECTOR EDIT PC:OK` at the top, the keystoned quad and selected corner in the diagram |
| 0:30 | Tap the glasses to pick a corner | `頂点 2 右上` and the white square in the diagram move |
| 1:00 | Hold to start "move with head", tilt your head a little, hold again to confirm | The corner moves slowly until the grid corner meets the surface corner. Looking straight ahead stops it (dead zone) |
| 2:00 | Double tap for fine (1px), finish with the phone's d-pad | The grid lines line up with the surface edges |
| 2:30 | With all four corners aligned, switch to colour bars, then physics | The content stays inside the warped quad |
| 3:00 | In the control panel, drag a corner far enough to make the quad concave | It is rejected and the previous shape is kept (`四角形が不正です` on the glasses) |
| 3:30 | Edit lock, save a preset, blackout | No adjustment while locked. Blackout fades over 0.4 s |
| 4:00 | Unplug the phone's USB (disconnect from the PC) | The projection keeps its last state, the HUD shows `PC 未接続: 調整停止`. The B key in the control panel still blacks out |
| 4:30 | Reconnect, then undo and redo | It steps back and forth through the history |

### Notes

- There is no strong flashing. The physics scene only circulates particles slowly.
- The head-direction signs are unverified on real hardware. If the corner moves the wrong way, toggle "左右を反転" / "上下を反転" (invert horizontal / vertical) on the phone.
- Presets are per resolution. A preset saved at another resolution cannot be applied.
