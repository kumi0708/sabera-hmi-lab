import { describe, expect, it } from "vitest";
import { ProjectionDirector, parseExport, type Preset } from "../server/director.ts";
import { fullFrame } from "../server/homography.ts";
import type { ActionPayload, AdjustPayload } from "../server/protocol.ts";

let n = 0;
const adj = (cornerIndex: number, dxPx: number, dyPx: number, extra: Partial<AdjustPayload> = {}): AdjustPayload => ({ commandId: `a${++n}`, cornerIndex, dxPx, dyPx, ...extra });
const act = (action: ActionPayload["action"], extra: Partial<ActionPayload> = {}): ActionPayload => ({ commandId: `c${++n}`, action, ...extra });
const CONSOLE = { console: true };
const PHONE = { console: false };

function make() {
  let id = 0;
  const saved: Preset[][] = [];
  const d = new ProjectionDirector({ wallClock: () => "2026-12-16T00:00:00Z", newId: () => `id${++id}`, onPresetsChanged: (p) => saved.push(p) });
  return { d, saved };
}

describe("頂点の調整と履歴", () => {
  it("10 回の調整を undo で戻し redo で同じ形を再現する", () => {
    const { d } = make();
    const shapes = [d.state().corners];
    for (let i = 0; i < 10; i++) {
      // 間隔を空けて別々のトランザクションにする
      expect(d.adjust("director", adj(i % 4, (i % 2 ? -1 : 1) * (8 + i), 5 + i), i * 1000).accepted).toBe(true);
      shapes.push(d.state().corners);
    }
    expect(d.state().historySize).toBe(10);
    for (let i = 9; i >= 0; i--) {
      expect(d.action("director", act("undo"), 20_000, PHONE).accepted).toBe(true);
      expect(d.state().corners).toEqual(shapes[i]);
    }
    expect(d.action("director", act("undo"), 20_000, PHONE).reason).toBe("NOTHING_TO_UNDO");
    for (let i = 1; i <= 10; i++) {
      expect(d.action("director", act("redo"), 20_000, PHONE).accepted).toBe(true);
      expect(d.state().corners).toEqual(shapes[i]);
    }
    expect(d.action("director", act("redo"), 20_000, PHONE).reason).toBe("NOTHING_TO_REDO");
  });

  it("同じ頂点への連続入力は 1 つのトランザクションにまとめる", () => {
    const { d } = make();
    for (let i = 0; i < 5; i++) d.adjust("director", adj(1, -8, 0), 100 * i);
    expect(d.state().historySize).toBe(1);
    expect(d.state().corners[1]).toEqual({ x: 1920 - 40, y: 0 });
    d.adjust("director", adj(2, 0, -8), 500); // 別の頂点
    d.adjust("director", adj(2, 0, -8), 5_000); // 間隔が空いた
    expect(d.state().historySize).toBe(3);
    d.action("director", act("undo"), 6_000, PHONE);
    d.action("director", act("undo"), 6_000, PHONE);
    d.action("director", act("undo"), 6_000, PHONE);
    expect(d.state().corners).toEqual(fullFrame(1920, 1080));
  });

  it("不正な形になる調整は拒否し、直前の正常値を保つ", () => {
    const { d } = make();
    expect(d.adjust("director", adj(2, -480, -270), 0).accepted).toBe(true);
    const before = d.state();
    const r = d.adjust("director", adj(2, -480, -270), 100); // 右下が右上と左下を結ぶ線上 → 凹み（退化）
    expect(r.accepted).toBe(false);
    expect(r.reason).toBe("INVALID_SHAPE");
    expect(d.state().corners).toEqual(before.corners);
    expect(d.state().revision).toBe(before.revision);
    expect(d.state().lastReject?.reason).toBe("INVALID_SHAPE");
    // 1 回の移動量の上限
    expect(d.adjust("director", adj(0, 600, 0), 0).reason).toBe("OUT_OF_RANGE");
    expect(d.adjust("director", adj(4, 1, 0), 0).reason).toBe("OUT_OF_RANGE");
  });

  it("不正な調整を 100 回続けても例外なく形を保つ", () => {
    const { d } = make();
    d.adjust("director", adj(0, 200, 100), 0);
    const good = d.state().corners;
    for (let i = 0; i < 100; i++) {
      const p = [adj(i % 4, (i % 2 ? 1 : -1) * 480, (i % 3 ? 1 : -1) * 270), adj(i % 4, Number.NaN, 0), adj(i % 4, 0.5, 0), adj(-1, 1, 1)][i % 4]!;
      for (let k = 0; k < 6; k++) {
        expect(() => d.adjust("director", p, 10_000 + i * 10 + k)).not.toThrow();
      }
    }
    // 交差・凹み・範囲外の手前で必ず止まり、検証済みの形だけが残る
    expect(d.checkQuad(d.state().corners)).toBeNull();
    expect(d.state().corners).not.toEqual([]);
    expect(Number.isFinite(d.state().matrix[0])).toBe(true);
    expect(good).toHaveLength(4);
  });

  it("revision が違う要求は拒否する", () => {
    const { d } = make();
    const rev = d.state().revision;
    expect(d.adjust("director", adj(0, 8, 0, { expectedRevision: rev }), 0).accepted).toBe(true);
    expect(d.adjust("director", adj(0, 8, 0, { expectedRevision: rev }), 0).reason).toBe("REVISION_MISMATCH");
  });
});

describe("ロック・暗転・選択", () => {
  it("ロック中は編集を拒否し、暗転とロック解除はできる", () => {
    const { d } = make();
    d.action("director", act("lock", { on: true }), 0, PHONE);
    expect(d.state().mode).toBe("LOCK");
    expect(d.adjust("director", adj(0, 8, 0), 0).reason).toBe("LOCKED");
    for (const a of ["undo", "select", "scene", "param", "load", "resetCorners"] as const) {
      expect(d.action("director", act(a, { cornerIndex: 1, scene: "bars", key: "hue", value: 10, presetId: "x" }), 0, PHONE).reason).toBe("LOCKED");
    }
    expect(d.action("director", act("blackout"), 0, PHONE).accepted).toBe(true);
    expect(d.state().blackout).toBe(true);
    expect(d.action("director", act("lock", { on: false }), 0, PHONE).accepted).toBe(true);
    expect(d.state().mode).toBe("EDIT");
  });

  it("粗/細の増分は解像度に比例し、細は 1px", () => {
    const { d } = make();
    expect(d.state().stepPx).toBe(8);
    d.action("director", act("step", { stepMode: "fine" }), 0, PHONE);
    expect(d.state().stepPx).toBe(1);
    d.action("console", act("resolution", { width: 3840, height: 2160 }), 0, CONSOLE);
    expect(d.state().coarsePx).toBe(16);
    d.action("console", act("resolution", { width: 1280, height: 720 }), 0, CONSOLE);
    expect(d.state().coarsePx).toBe(5);
  });
});

describe("シーンとパラメータ", () => {
  it("範囲内だけ受け付け、刻みに丸めて履歴に残す", () => {
    const { d } = make();
    expect(d.action("director", act("param", { key: "gravity", value: 3.3 }), 0, PHONE).accepted).toBe(true);
    expect(d.state().params.gravity).toBe(3.5);
    expect(d.action("director", act("param", { key: "brightness", value: 1 }), 0, PHONE).reason).toBe("OUT_OF_RANGE");
    expect(d.action("director", act("param", { key: "nope" as never, value: 1 }), 0, PHONE).reason).toBe("SCHEMA");
    expect(d.action("director", act("scene", { scene: "physics" }), 5_000, PHONE).accepted).toBe(true);
    expect(d.state().history[0]!.label).toContain("物理演算");
    d.action("director", act("undo"), 6_000, PHONE);
    expect(d.state().scene).toBe("grid");
    expect(d.state().params.gravity).toBe(3.5);
  });
});

describe("プリセット", () => {
  it("解像度別に保存し、違う解像度のプリセットは適用しない", () => {
    const { d, saved } = make();
    d.adjust("director", adj(0, 64, 32), 0);
    d.action("director", act("save", { name: "会場A" }), 1, PHONE);
    const p1080 = d.state().presets[0]!;
    expect(p1080).toMatchObject({ name: "会場A", width: 1920, height: 1080 });
    expect(saved).toHaveLength(1);

    d.action("console", act("resolution", { width: 1280, height: 720 }), 2, CONSOLE);
    // 正規化座標を保って変換される
    expect(d.state().corners[0]).toEqual({ x: Math.round((64 * 1280) / 1920), y: Math.round((32 * 720) / 1080) });
    expect(d.state().historySize).toBe(0);
    const r = d.action("director", act("load", { presetId: p1080.id }), 3, PHONE);
    expect(r.reason).toBe("RESOLUTION_MISMATCH");
    expect(d.state().corners[0]).toEqual({ x: 43, y: 21 });

    d.action("console", act("resolution", { width: 1920, height: 1080 }), 4, CONSOLE);
    d.action("director", act("resetCorners"), 5, PHONE);
    expect(d.action("director", act("load", { presetId: p1080.id }), 6, PHONE).accepted).toBe(true);
    expect(d.state().corners[0]).toEqual({ x: 64, y: 32 });
    // 適用も取り消せる
    d.action("director", act("undo"), 7, PHONE);
    expect(d.state().corners[0]).toEqual({ x: 0, y: 0 });
  });

  it("同じ名前は上書きし、削除と解像度変更は操作パネルだけ", () => {
    const { d } = make();
    d.action("director", act("save", { name: "X" }), 0, PHONE);
    d.adjust("director", adj(0, 8, 8), 10);
    d.action("director", act("save", { name: "X" }), 20, PHONE);
    expect(d.state().presets).toHaveLength(1);
    const id = d.state().presets[0]!.id;
    expect(d.action("director", act("deletePreset", { presetId: id }), 0, PHONE).reason).toBe("ROLE_DENIED");
    expect(d.action("director", act("resolution", { width: 1280, height: 720 }), 0, PHONE).reason).toBe("ROLE_DENIED");
    expect(d.action("console", act("deletePreset", { presetId: id }), 0, CONSOLE).accepted).toBe(true);
    expect(d.state().presets).toHaveLength(0);
    expect(d.action("console", act("resolution", { width: 1000, height: 700 }), 0, CONSOLE).reason).toBe("OUT_OF_RANGE");
  });

  it("JSON 書き出しを読み込み直せ、不正なプリセットは捨てる", () => {
    const { d } = make();
    d.adjust("director", adj(3, 40, -20), 0);
    d.action("director", act("save", { name: "会場B" }), 1, PHONE);
    const doc = JSON.parse(JSON.stringify(d.exportDocument())) as { presets: Preset[] };
    expect(parseExport(doc)).toHaveLength(1);
    doc.presets.push({ ...doc.presets[0]!, id: "bad", corners: [{ x: 0, y: 0 }, { x: 1920, y: 1080 }, { x: 1920, y: 0 }, { x: 0, y: 1080 }] });
    doc.presets.push({ ...doc.presets[0]!, id: "bad2", width: 999 });
    const other = make().d;
    expect(other.action("console", act("import", { data: doc }), 0, CONSOLE).accepted).toBe(true);
    expect(other.state().presets.map((p) => p.name)).toEqual(["会場B"]);
    expect(other.action("console", act("import", { data: { format: "other" } }), 0, CONSOLE).reason).toBe("SCHEMA");
  });
});
