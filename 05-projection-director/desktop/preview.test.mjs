import test from "node:test";
import assert from "node:assert/strict";
test("描画命令、移動、保存復元、ロック、暗転",async()=>{
  let strokes=0;
  const ctx={clearRect(){strokes=0},beginPath(){},moveTo(){},lineTo(){},stroke(){strokes++},arc(){},fill(){}};
  const buttons=Array.from({length:11},()=>({}));
  const nodes={canvas:{getContext:()=>ctx},select:{selectedIndex:0},input:{checked:true},output:{},p:{}};
  globalThis.document={querySelector:s=>nodes[s],querySelectorAll:()=>buttons};
  const data=new Map();
  globalThis.localStorage={getItem:k=>data.get(k),setItem:(k,v)=>data.set(k,v)};
  try {
    await import("./preview.mjs");
    assert.equal(strokes,52);
    const click=i=>buttons[i].onclick();
    click(3); click(6); click(3); click(7);
    assert.match(nodes.output.textContent,/^1 × 0/);
    click(9);click(3);
    assert.match(nodes.output.textContent,/^1 × 0.*LOCK/);
    click(10);assert.equal(strokes,0);
    click(10);assert.equal(strokes,52);
  } finally {
    delete globalThis.document;
    delete globalThis.localStorage;
  }
});
