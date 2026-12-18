// Windows: 専用ループバックサーバーを立て、通常はスキップされるJVM結合テストを実行する。
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import { readdir, readFile } from "node:fs/promises";
import assert from "node:assert/strict";

const cases = [
  ["01-machine-link", "MachineLinkServer", "ML"],
  ["05-projection-director", "ProjectionServer", "PD"],
  ["07-hidden-world", "HiddenWorldServer", "HW"],
] as const;
for (const [dir, name, prefix] of cases) {
  if (process.argv.length > 2 && !process.argv.includes(prefix)) continue;
  const base = new URL("../" + dir + "/", import.meta.url);
  const mod = await import(new URL("desktop/server/app.ts", base).href);
  const server = new mod[name]({ port: 0, log: () => {} });
  try {
    await server.start();
    const b = server.bridge;
    const env = { ...process.env, [prefix + "_IT_PORT"]: String(b.boundPort) };
    if (prefix === "ML") env.ML_IT_CODE = b.pairingCode.code;
    else env[prefix + "_IT_TOKEN"] = b.consoleToken;
    const args = ["-Pandroid.builder.sdkDownload=false", ":app:testDebugUnitTest", "--rerun"];
    const windows = process.platform === "win32";
    const child = spawn(windows ? "cmd.exe" : "./gradlew", windows ? ["/d", "/c", "gradlew.bat", ...args] : args,
      { cwd: fileURLToPath(new URL("android/", base)), env, windowsHide: true, stdio: "inherit" });
    const code = await new Promise((resolve, reject) => {
      child.on("error", reject);
      child.on("exit", resolve);
    });
    assert.equal(code, 0);
    const results = new URL("android/app/build/test-results/testDebugUnitTest/", base);
    const file = (await readdir(results)).find(f => f.endsWith(".PcServerIntegrationTest.xml"));
    assert.ok(file);
    const xml = await readFile(new URL(file, results), "utf8");
    assert.match(xml, /tests="[1-9]/);
    assert.match(xml, /skipped="0"/);
    console.log(dir, "JVM + PC OK");
  } finally {
    await server.stop();
  }
}
