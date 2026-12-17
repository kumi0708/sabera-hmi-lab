export const unit = [[0,0],[1,0],[1,1],[0,1]];
// 単位正方形から時計回りの四隅への射影変換。座標系は左上原点。
export function matrix(q) {
  if (!Array.isArray(q) || q.length !== 4) return null;
  let area = 0;
  for (let i=0;i<4;i++) {
    const a=q[i], b=q[(i+1)%4], c=q[(i+2)%4];
    if (![a,b,c].every(p=>Array.isArray(p) && p.length===2 &&
      Number.isFinite(p[0]) && Number.isFinite(p[1]) && p.every(v=>v>=0 && v<=1))) return null;
    if ((b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]) <= 1e-7) return null;
    area += a[0]*b[1]-a[1]*b[0];
  }
  if (area < 0.002) return null;
  const [[x,y],[u,v],[r,s],[w,z]]=q;
  const dx=x-u+r-w, dy=y-v+s-z;
  const det=(u-r)*(z-s)-(w-r)*(v-s);
  const g=(dx*(z-s)-dy*(w-r))/det;
  const h=((u-r)*dy-(v-s)*dx)/det;
  const m=[u-x+g*u,w-x+h*w,x,v-y+g*v,z-y+h*z,y,g,h,1];
  return m.every(Number.isFinite) && Math.min(1+g,1+h,1+g+h)>1e-8 ? m : null;
}

export function project(m,[x,y]) {
  const t=m[6]*x+m[7]*y+1;
  return [(m[0]*x+m[1]*y+m[2])/t,(m[3]*x+m[4]*y+m[5])/t];
}

export class Warp {
  #history = [structuredClone(unit)];
  #pos = 0;
  #size;
  connected = true;
  locked = false;
  blackout = false;
  constructor(width,height) {
    if (![width,height].every(n=>Number.isSafeInteger(n)&&n>0)) throw RangeError("resolution");
    this.#size=[width,height];
  }
  get corners() { return structuredClone(this.#history[this.#pos]); }
  get editable() { return this.connected && !this.locked; }
  preset() { return {size:[...this.#size], corners:this.corners}; }
  load(p) {
    if (!this.editable || !Array.isArray(p?.size) || p.size.length!==2 ||
        !this.#size.every((v,i)=>v===p.size[i]) || !matrix(p.corners)) return false;
    this.#history.splice(this.#pos+1,Infinity,structuredClone(p.corners));
    this.#pos++;
    return true;
  }
  adjust(i,dx,dy,fine=true) {
    if (!Number.isInteger(i) || i<0 || i>3 || ![dx,dy].every(Number.isFinite)) return false;
    const p=this.preset();
    p.corners[i][0]+=dx*(fine?1:8)/this.#size[0];
    p.corners[i][1]+=dy*(fine?1:8)/this.#size[1];
    return this.load(p);
  }
  undo() { if (this.editable && this.#pos>0) this.#pos--; }
  redo() { if (this.editable && this.#pos+1<this.#history.length) this.#pos++; }
}
