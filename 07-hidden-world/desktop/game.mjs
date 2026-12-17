// サーバー専用。公開スナップショットと解答を別々に構築する。
function puzzles(seed) {
  let state = seed >>> 0;
  function pick(n) {
    state = (Math.imul(state, 1664525) + 1013904223) >>> 0;
    return Math.floor(state / 4294967296 * n);
  }
  function shuffle(items) {
    for (let i = items.length - 1; i > 0; i--) {
      const j = pick(i + 1);
      [items[i], items[j]] = [items[j], items[i]];
    }
    return items;
  }
  // 左上から右下へ、必ず4×4の内部に収まる経路。
  return [shuffle(["◆","▲","●","■"]), shuffle(["E","E","E","S","S","S"]), [100 + pick(900)]];
}

export class Game {
  #keys;
  #clock;
  #last;
  #time = 480000;
  #phase = "lobby";
  #stage = 0;
  #entered = [];
  #errors = 0;
  #revision = 0;
  #hints = 0;
  #mark = false;
  #id = crypto.randomUUID();
  constructor(seed, clock = () => performance.now()) {
    this.#keys = puzzles(seed);
    this.#clock = clock;
    this.#last = clock();
  }
  #tick() {
    const now = this.#clock();
    if (this.#phase === "playing") {
      this.#time = Math.max(0, this.#time - Math.max(0, now - this.#last));
      if (!this.#time) { this.#phase = "timeout"; this.#revision++; }
    }
    this.#last = now;
  }
  snapshot(role) {
    this.#tick();
    const base = {
      puzzleId: this.#id + "-" + this.#stage, revision: this.#revision,
      phase: this.#phase, stage: this.#stage + 1, remainingMs: Math.ceil(this.#time),
      errors: this.#errors, hints: this.#hints, marked: this.#mark,
      score: Math.max(0, Math.floor(this.#time / 1000) - this.#hints * 5)
    };
    if (role === "operator") return { ...base, entered: [...this.#entered] };
    if (role !== "decoder") throw Error("unknown role");
    return { ...base, clue: this.#phase === "playing" ? [...this.#keys[this.#stage]] : [] };
  }
  disconnect() {
    this.#tick();
    if (this.#phase === "playing") { this.#phase = "paused"; this.#revision++; }
  }
  action(role, { puzzleId, revision, target }) {
    const s = this.snapshot(role);
    if (puzzleId !== s.puzzleId || revision !== s.revision) return false;
    if (role === "operator" && target === "next" && ["lobby","tutorial","paused"].includes(s.phase)) {
      this.#phase = s.phase === "lobby" ? "tutorial" : "playing";
    } else if (s.phase !== "playing") return false;
    else if (role === "decoder" && target === "mark") {
      this.#hints++;
      this.#mark = true;
    } else if (role === "operator") {
      const key = this.#keys[this.#stage];
      this.#mark = false;
      if (target !== key[this.#entered.length]) {
        this.#errors++;
        this.#time = Math.max(0, this.#time - 10000);
        if (!this.#time) this.#phase = "timeout";
      } else {
        this.#entered.push(target);
        if (this.#entered.length === key.length) {
          this.#entered = [];
          if (this.#stage === 2) this.#phase = "escaped";
          else this.#stage++;
        }
      }
    } else return false;
    this.#revision++;
    return true;
  }
}
