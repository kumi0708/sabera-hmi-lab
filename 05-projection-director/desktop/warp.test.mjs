import test from "node:test";
import assert from "node:assert/strict";
import {Warp,matrix,project,unit} from "./warp.mjs";
test("4Kの四隅が1px以内",()=>{
  for (const q of [unit,[[.1,.1],[.8,.2],[1,1],[0,1]],[[.49,0],[.51,0],[1,1],[0,1]]]) {
    const m=matrix(q);
    unit.forEach((u,i)=>project(m,u).forEach((v,j)=>assert.ok(Math.abs(v-q[i][j])*3840<1)));
  }
});
test("不正形状100件と非数値は直前値を保持",()=>{
  const w=new Warp(1920,1080);
  for(let i=1;i<=100;i++) {
    assert.equal(w.load({size:[1920,1080], corners:[[0,0],[1,1],[1,i/101],[0,1]]}),false);
  }
  for(const point of [[NaN,0],[Infinity,1],[0,1],[.9,.9],null]) {
    assert.equal(w.load({size:[1920,1080],corners:[point,...unit.slice(1)]}),false);
  }
  assert.deepEqual(w.corners,unit);
});
test("履歴10件、解像度、切断、ロック",()=>{
  const w=new Warp(1920,1080);
  for(let i=0;i<10;i++) assert.ok(w.adjust(0,1,1,false));
  const p=w.preset();
  for(let i=0;i<10;i++) w.undo();
  assert.deepEqual(w.corners,unit);
  for(let i=0;i<10;i++) w.redo();
  assert.deepEqual(w.preset(),p);
  assert.equal(new Warp(1280,720).load(p),false);
  w.connected=false;
  assert.equal(w.adjust(1,-1,0),false);
  w.connected=true; w.locked=true; w.undo();
  assert.deepEqual(w.preset(),p);
});
