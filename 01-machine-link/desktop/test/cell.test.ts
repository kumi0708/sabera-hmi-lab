import { describe, expect, it } from "vitest";
import { ARM_TTL_MS, ProductionCell, TICK_MS } from "../server/cell.ts";
import { EQUIPMENT_IDS, type EquipmentId } from "../server/protocol.ts";

let n = 0;
const cid = () => `c${++n}`;

function runFor(cell: ProductionCell, start: number, ms: number): number {
  let t = start;
  const end = start + ms;
  while (t < end) {
    t += TICK_MS;
    cell.tick(t);
  }
  return t;
}

function armAndStart(cell: ProductionCell, id: EquipmentId, now: number): number {
  const eq = cell.equipment.get(id)!;
  expect(cell.arm({ commandId: cid(), equipmentId: id, expectedRevision: eq.revision }, now).accepted).toBe(true);
  expect(cell.command({ commandId: cid(), equipmentId: id, action: "start", expectedRevision: eq.revision }, now).accepted).toBe(true);
  return runFor(cell, now, TICK_MS * 2);
}

describe("ProductionCell 状態遷移（SPEC 6章）", () => {
  it("正常操作 20 回で要求と最終状態が一致する", () => {
    const cell = new ProductionCell();
    let t = 0;
    for (let i = 0; i < 20; i++) {
      const id = EQUIPMENT_IDS[i % 3]!;
      const speed = [25, 50, 75, 100][i % 4]!;
      const eq = cell.equipment.get(id)!;
      expect(cell.command({ commandId: cid(), equipmentId: id, action: "setSpeed", speedPct: speed, expectedRevision: eq.revision }, t).accepted).toBe(true);
      t = armAndStart(cell, id, t);
      expect(eq.mode).toBe("RUNNING");
      expect(eq.speedPct).toBe(speed);
      expect(cell.command({ commandId: cid(), equipmentId: id, action: "stop" }, t).accepted).toBe(true);
      expect(eq.mode).toBe("STOPPED");
      t = runFor(cell, t, 100);
    }
  });

  it("アームせずに開始・revision 不一致・期限切れの開始を拒否する", () => {
    const cell = new ProductionCell();
    const eq = cell.equipment.get("conveyor")!;
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "start", expectedRevision: eq.revision }, 0).reason).toBe("NOT_ARMED");

    cell.arm({ commandId: cid(), equipmentId: "conveyor", expectedRevision: eq.revision }, 0);
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "start", expectedRevision: eq.revision - 1 }, 10).reason).toBe("REVISION_MISMATCH");

    // 期限切れ: tick で STOPPED に戻り、開始は NOT_ARMED になる
    const t = runFor(cell, 0, ARM_TTL_MS + 50);
    expect(eq.mode).toBe("STOPPED");
    expect(eq.stopReason).toBe("ARM_EXPIRED");
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "start", expectedRevision: eq.revision }, t).accepted).toBe(false);
  });

  it("tick 前でもアーム期限を過ぎた開始は ARM_EXPIRED", () => {
    const cell = new ProductionCell();
    const eq = cell.equipment.get("gate")!;
    cell.arm({ commandId: cid(), equipmentId: "gate", expectedRevision: eq.revision }, 0);
    expect(cell.command({ commandId: cid(), equipmentId: "gate", action: "start", expectedRevision: eq.revision }, ARM_TTL_MS + 1).reason).toBe("ARM_EXPIRED");
  });

  it("ジャム中は開始できず、解消後もリセットと再アームなしに再開しない", () => {
    const cell = new ProductionCell();
    let t = armAndStart(cell, "conveyor", 0);
    const eq = cell.equipment.get("conveyor")!;
    cell.injectFault("conveyor", "JAM", t);
    expect(eq.mode).toBe("FAULT");
    expect(cell.arm({ commandId: cid(), equipmentId: "conveyor", expectedRevision: eq.revision }, t).reason).toBe("FAULT_ACTIVE");
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "start", expectedRevision: eq.revision }, t).reason).toBe("FAULT_ACTIVE");
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "reset" }, t).reason).toBe("FAULT_ACTIVE");

    cell.clearFaultCause("conveyor", t);
    t = runFor(cell, t, 1000);
    expect(eq.mode).toBe("FAULT"); // 勝手に復帰しない
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "reset" }, t).accepted).toBe(true);
    t = runFor(cell, t, 1000);
    expect(eq.mode).toBe("STOPPED"); // 勝手に再始動しない
    expect(cell.command({ commandId: cid(), equipmentId: "conveyor", action: "start", expectedRevision: eq.revision }, t).reason).toBe("NOT_ARMED");
    t = armAndStart(cell, "conveyor", t);
    expect(eq.mode).toBe("RUNNING");
  });

  it("運転中の速度変更は拒否し、停止は常に受け付ける", () => {
    const cell = new ProductionCell();
    const t = armAndStart(cell, "turntable", 0);
    expect(cell.command({ commandId: cid(), equipmentId: "turntable", action: "setSpeed", speedPct: 100 }, t).reason).toBe("RUNNING_SPEED_LOCKED");
    expect(cell.command({ commandId: cid(), equipmentId: "turntable", action: "setSpeed", speedPct: 33 }, t).reason).toBe("OUT_OF_RANGE");
    // 停止は revision を問わない
    expect(cell.command({ commandId: cid(), equipmentId: "turntable", action: "stop", expectedRevision: -5 }, t).accepted).toBe(true);
    expect(cell.command({ commandId: cid(), equipmentId: "turntable", action: "stop" }, t).accepted).toBe(true);
  });

  it("無通信 500ms + 1tick 以内に運転中とアーム中の設備を止める", () => {
    const cell = new ProductionCell(500);
    let t = 0;
    cell.operatorHeard(t);
    t = armAndStart(cell, "conveyor", t);
    cell.operatorHeard(t);
    const gate = cell.equipment.get("gate")!;
    cell.arm({ commandId: cid(), equipmentId: "gate", expectedRevision: gate.revision }, t);
    const silenceStart = t;
    while (cell.equipment.get("conveyor")!.mode === "RUNNING") {
      t += TICK_MS;
      cell.tick(t);
      if (t - silenceStart > 2000) throw new Error("止まらない");
    }
    expect(t - silenceStart).toBeLessThanOrEqual(500 + TICK_MS + 1e-6);
    expect(cell.equipment.get("conveyor")!.stopReason).toBe("WATCHDOG");
    expect(gate.mode).toBe("STOPPED");
  });

  it("操作端末の離脱で即座に止める", () => {
    const cell = new ProductionCell();
    cell.operatorHeard(0);
    const t = armAndStart(cell, "gate", 0);
    cell.operatorGone(t, "closed");
    expect(cell.equipment.get("gate")!.mode).toBe("STOPPED");
  });

  it("通信断の注入中は受信を数えず、ウォッチドッグが働く", () => {
    const cell = new ProductionCell(500);
    cell.operatorHeard(0);
    let t = armAndStart(cell, "conveyor", 0);
    cell.injectCommBlackout(2000, t);
    for (let i = 0; i < 60; i++) {
      t += TICK_MS;
      cell.operatorHeard(t); // 届いても無視される
      cell.tick(t);
    }
    expect(cell.equipment.get("conveyor")!.mode).toBe("STOPPED");
  });

  it("3 設備は独立に動き、流れた個数を数える", () => {
    const cell = new ProductionCell(10_000_000, 7);
    let t = 0;
    for (const id of EQUIPMENT_IDS) {
      const eq = cell.equipment.get(id)!;
      cell.command({ commandId: cid(), equipmentId: id, action: "setSpeed", speedPct: 100, expectedRevision: eq.revision }, t);
      t = armAndStart(cell, id, t);
    }
    t = runFor(cell, t, 30_000);
    const c = cell.equipment.get("conveyor")!.count;
    const g = cell.equipment.get("gate")!.count;
    expect(c).toBeGreaterThan(5);
    expect(g).toBeGreaterThan(3);
    expect(g).toBeLessThanOrEqual(c);
    const s = cell.snapshot(t).stats;
    expect(s.passed + s.rejected).toBe(g);

    // 回転台だけ止めると、コンベアは動き続けるがゲートには届かなくなる
    cell.command({ commandId: cid(), equipmentId: "turntable", action: "stop" }, t);
    const gBefore = cell.equipment.get("gate")!.count;
    t = runFor(cell, t, 20_000);
    expect(cell.equipment.get("conveyor")!.mode).toBe("RUNNING");
    expect(cell.equipment.get("gate")!.count - gBefore).toBeLessThanOrEqual(2);
  });

  it("タイムラインに要求・受理・実行・拒否が commandId 付きで残る", () => {
    const cell = new ProductionCell();
    const eq = cell.equipment.get("conveyor")!;
    cell.arm({ commandId: "A", equipmentId: "conveyor", expectedRevision: eq.revision }, 0, "evt-1");
    cell.command({ commandId: "B", equipmentId: "conveyor", action: "start", expectedRevision: eq.revision }, 1, "evt-2");
    cell.command({ commandId: "C", equipmentId: "conveyor", action: "start", expectedRevision: 0 }, 2, "evt-3");
    cell.tick(20);
    const tl = cell.timelineSince(0);
    const kinds = (id: string) => tl.filter((e) => e.commandId === id).map((e) => e.kind);
    expect(kinds("A")).toEqual(["REQUEST", "ACCEPTED"]);
    expect(kinds("B")).toEqual(["REQUEST", "ACCEPTED", "EXECUTED"]);
    expect(kinds("C")).toEqual(["REQUEST", "REJECTED"]);
    expect(tl.find((e) => e.commandId === "A")!.eventId).toBe("evt-1");
  });
});
