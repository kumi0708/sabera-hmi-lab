// タイムラインの保持と CSV 出力（ML-05）。
import type { TimelineEvent } from "../server/protocol.ts";

export class TimelineStore {
  private readonly bySeq = new Map<number, TimelineEvent>();
  constructor(private readonly capacity = 5000) {}

  /** 再接続時の再送を含め、seq で重複を除いて追加する。新しく増えた件数を返す。 */
  add(events: TimelineEvent[]): number {
    let added = 0;
    for (const e of events) {
      if (this.bySeq.has(e.seq)) continue;
      this.bySeq.set(e.seq, e);
      added++;
    }
    if (this.bySeq.size > this.capacity) {
      const drop = [...this.bySeq.keys()].sort((a, b) => a - b).slice(0, this.bySeq.size - this.capacity);
      drop.forEach((k) => this.bySeq.delete(k));
    }
    return added;
  }

  /** seq 昇順。 */
  all(): TimelineEvent[] {
    return [...this.bySeq.values()].sort((a, b) => a.seq - b.seq);
  }

  clear(): void {
    this.bySeq.clear();
  }
}

const CSV_HEADER = ["seq", "server_ms", "kind", "equipment", "command_id", "event_id", "detail"];

function csvCell(v: string | number | null): string {
  if (v === null) return "";
  const s = String(v);
  // 表計算ソフトの数式として解釈されないよう、先頭が = + - @ の文字列はクォートの内側で ' を前置する。
  const safe = /^[=+\-@\t\r]/.test(s) && typeof v === "string" ? `'${s}` : s;
  return /[",\r\n]/.test(safe) || safe !== s ? `"${safe.replace(/"/g, '""')}"` : safe;
}

export function toCsv(events: TimelineEvent[]): string {
  const rows = events.map((e) =>
    [e.seq, e.atServerMs.toFixed(1), e.kind, e.equipmentId, e.commandId, e.eventId, e.detail].map(csvCell).join(","),
  );
  // Excel で文字化けしないよう BOM を付ける。改行は CRLF（RFC 4180）。
  return "﻿" + [CSV_HEADER.join(","), ...rows].join("\r\n") + "\r\n";
}
