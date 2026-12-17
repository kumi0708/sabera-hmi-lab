import test from "node:test";
import assert from "node:assert/strict";
import { Game } from "./game.mjs";

const act = (g,target) => g.action("operator",{ ...g.snapshot("operator"),target });
test("100 seedで3問を解き、役割別公開項目と再送拒否を確認", () => {
  for (let i=0;i<100;i++) {
    const g = new Game(i,()=>0);
    act(g,"next"); act(g,"next");
    for (let stage=1;stage<=3;stage++) {
      const s = g.snapshot("operator");
      assert.equal(s.stage,stage);
      assert.ok(!("clue" in s));
      const { clue } = g.snapshot("decoder");
      if (stage===1) assert.equal(new Set(clue).size,4);
      if (stage===2) for (const d of ["E","S"]) assert.equal(clue.filter(x=>x===d).length,3);
      if (stage===3) assert.ok(clue[0]>=100 && clue[0]<=999);
      for (const target of clue) assert.ok(act(g,target));
      assert.equal(g.action("operator",{...s,target:clue[0]}),false);
    }
    assert.equal(g.snapshot("operator").phase,"escaped");
  }
});
test("誤答、切断と復帰、時間切れ、再挑戦",()=>{
  let now=0;
  const g=new Game(7,()=>now);
  act(g,"next"); act(g,"next"); act(g,"?");
  g.disconnect(); now+=500000;
  assert.equal(g.snapshot("operator").remainingMs,470000);
  act(g,"next"); now+=470000;
  assert.equal(g.snapshot("operator").phase,"timeout");
  const retry=new Game(7);
  assert.equal(retry.action("operator",{...g.snapshot("operator"),revision:0,target:"next"}),false);
});
