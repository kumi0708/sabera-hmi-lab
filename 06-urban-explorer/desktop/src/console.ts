import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";

const APP_ID = "urbanexplorer";
const statusEl = document.getElementById("status")!;
const listEl = document.getElementById("poi-list")!;

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({
  url: bridgeUrlFromLocation(),
  appId: APP_ID,
  role: "console",
  clientName: "Urban Explorer Console",
  token,
});
bridge.onState((s) => { statusEl.textContent = s.kind; statusEl.className = s.kind === "ready" ? "connected" : ""; });
bridge.onMessage((env) => {
  if (env.type === "urban.selection" && typeof env.payload.poiId === "string") {
    statusEl.textContent = "ready / 選択中のPOI: " + env.payload.poiId.slice(0, 64);
  }
  if (env.type === "poi.list") {
    const pois = (env.payload as { pois: Array<{ poiId: string; name: string; category: string; description: string; lat: number; lon: number }> }).pois;
    listEl.innerHTML = pois.map(p => `
      <div class="poi-card">
        <div class="poi-name">${p.name}</div>
        <span class="poi-cat">${p.category}</span>
        <div class="poi-desc">${p.description}</div>
        <div class="poi-coord">${p.lat.toFixed(4)}, ${p.lon.toFixed(4)}</div>
      </div>`).join("");
  }
});
bridge.start();
