import { Warp, matrix, project } from "./warp.mjs";
const $ = s=>document.querySelector(s);
const w=new Warp(1920,1080);
const ctx=$("canvas").getContext("2d");
const buttons=[...document.querySelectorAll("button")];
const key="projection.sim.1920x1080";
const selected=()=>$("select").selectedIndex;
function draw(){
  const m=matrix(w.corners);
  const xy=p=>project(m,p).map((v,i)=>v*(i?1080:1920));
  const point=xy([[0,0],[1,0],[1,1],[0,1]][selected()]);
  $("output").textContent=point.map(Math.round).join(" × ")+" px   /   "+(w.blackout?"BLACK":w.locked?"LOCK":"EDIT");
  buttons.forEach((b,i)=>b.disabled=i<9&&!w.editable);
  buttons[9].textContent=w.locked?"解除":"ロック";
  buttons[10].textContent=w.blackout?"表示":"暗転";
  ctx.clearRect(0,0,1920,1080);
  if(w.blackout)return;
  ctx.lineWidth=3;
  for(const axis of [0,1]){
    const n=axis?18:32;
    for(let i=0;i<=n;i++){
      const p=t=>xy(axis?[t,i/n]:[i/n,t]);
      ctx.strokeStyle=i===n/2?"#b98b53":"#396b70";
      ctx.beginPath();ctx.moveTo(...p(0));ctx.lineTo(...p(1));ctx.stroke();
    }
  }
  ctx.fillStyle="#64d6b9";
  ctx.beginPath();ctx.arc(...point,24,0,Math.PI*2);ctx.fill();
}
function operate(i){
  if(i<9&&!w.editable)return;
  const status=$("p");
  status.textContent="";
  try {
    if(i<4){
      if(!w.adjust(selected(),...[[-1,0],[0,-1],[0,1],[1,0]][i],$("input").checked))
        status.textContent="範囲外または不正な形状のため変更を保持しました。";
    } else if(i===4) w.undo();
    else if(i===5) w.redo();
    else if(i===6){localStorage.setItem(key,JSON.stringify(w.preset()));status.textContent="保存しました";}
    else if(i===7){if(!w.load(JSON.parse(localStorage.getItem(key))))status.textContent="有効な保存データがありません";}
    else if(i===8){
      const a=document.createElement("a");
      a.download="projection-1920x1080.json";
      a.href="data:application/json,"+encodeURIComponent(JSON.stringify(w.preset()));a.click();
    } else if(i===9) w.locked=!w.locked;
    else w.blackout=!w.blackout;
  } catch {status.textContent="保存データを扱えませんでした";}
  draw();
}
buttons.forEach((b,i)=>b.onclick=()=>operate(i));
$("select").onchange=draw;
document.onkeydown=e=>{
  const i=["ArrowLeft","ArrowUp","ArrowDown","ArrowRight"].indexOf(e.key);
  if(i>=0&&e.target!==$("select")){e.preventDefault();operate(i);}
};
draw();
