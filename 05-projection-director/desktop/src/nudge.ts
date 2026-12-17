// 左上原点。キーボードと方向ボタンで同じ移動量を使う。
export function nudgeDelta(dir: string, step: number): [number, number] | undefined {
  switch (dir) {
    case "right": return [step, 0];
    case "down": return [0, step];
    case "left": return [-step, 0];
    case "up": return [0, -step];
    default: return undefined;
  }
}
