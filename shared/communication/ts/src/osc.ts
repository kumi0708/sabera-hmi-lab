// OSC 1.0 のメッセージ符号化・復号と、ループバック限定の UDP 送信。
// MASTER_SPEC 5章: UDP/OSC は認証付きブリッジ内のローカル経路に限定する。
import { createSocket, type Socket } from "node:dgram";

export type OscArg = { type: "i"; value: number } | { type: "f"; value: number } | { type: "s"; value: string } | { type: "T" } | { type: "F" };

export interface OscMessage {
  address: string;
  args: OscArg[];
}

const pad4 = (n: number) => (n + 3) & ~3;

function oscString(s: string): Buffer {
  const raw = Buffer.from(s, "utf8");
  const out = Buffer.alloc(pad4(raw.length + 1));
  raw.copy(out);
  return out;
}

export function encodeOsc(msg: OscMessage): Buffer {
  if (!msg.address.startsWith("/")) throw new Error("OSC アドレスは / で始める必要があります");
  const tags = "," + msg.args.map((a) => a.type).join("");
  const parts: Buffer[] = [oscString(msg.address), oscString(tags)];
  for (const a of msg.args) {
    if (a.type === "i") {
      if (!Number.isInteger(a.value) || a.value < -(2 ** 31) || a.value >= 2 ** 31) throw new Error("int32 の範囲外です");
      const b = Buffer.alloc(4);
      b.writeInt32BE(a.value);
      parts.push(b);
    } else if (a.type === "f") {
      if (!Number.isFinite(a.value)) throw new Error("float32 に NaN / 無限大は送れません");
      const b = Buffer.alloc(4);
      b.writeFloatBE(a.value);
      parts.push(b);
    } else if (a.type === "s") {
      parts.push(oscString(a.value));
    }
  }
  return Buffer.concat(parts);
}

function readString(buf: Buffer, off: number): [string, number] {
  const end = buf.indexOf(0, off);
  if (end < 0) throw new Error("文字列が終端していません");
  return [buf.toString("utf8", off, end), pad4(end + 1)];
}

export function decodeOsc(buf: Buffer): OscMessage {
  const [address, o1] = readString(buf, 0);
  if (!address.startsWith("/")) throw new Error("アドレスが不正です");
  const [tags, o2] = readString(buf, o1);
  if (!tags.startsWith(",")) throw new Error("型タグが不正です");
  let off = o2;
  const args: OscArg[] = [];
  for (const t of tags.slice(1)) {
    if (t === "i") { args.push({ type: "i", value: buf.readInt32BE(off) }); off += 4; }
    else if (t === "f") { args.push({ type: "f", value: buf.readFloatBE(off) }); off += 4; }
    else if (t === "s") { const [s, o] = readString(buf, off); args.push({ type: "s", value: s }); off = o; }
    else if (t === "T" || t === "F") args.push({ type: t });
    else throw new Error(`未対応の型タグ ${t}`);
  }
  return { address, args };
}

/** ループバックにだけ送る OSC 送信器。 */
export class LoopbackOscSender {
  private readonly socket: Socket;
  sent = 0;

  constructor(private readonly port: number, private readonly host = "127.0.0.1") {
    if (host !== "127.0.0.1" && host !== "::1") throw new Error(`OSC はループバックにだけ送ります: ${host}`);
    this.socket = createSocket(host === "::1" ? "udp6" : "udp4");
  }

  send(msg: OscMessage): Promise<void> {
    const buf = encodeOsc(msg);
    return new Promise((ok, ng) => this.socket.send(buf, this.port, this.host, (err) => (err ? ng(err) : (this.sent++, ok()))));
  }

  close(): void {
    this.socket.close();
  }
}
