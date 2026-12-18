import * as THREE from "three";
import { BrowserBridge, bridgeUrlFromLocation, tokenFromLocation } from "@sabera-hmi/communication/browser";
import type { TwinSceneSnapshot, TwinObject } from "../server/protocol.js";

const statusEl = document.getElementById("status")!;

const renderer = new THREE.WebGLRenderer({ antialias: true });
renderer.setPixelRatio(devicePixelRatio);
renderer.setSize(innerWidth, innerHeight);
renderer.shadowMap.enabled = true;
document.body.prepend(renderer.domElement);

const scene = new THREE.Scene();
scene.background = new THREE.Color(0x060810);
scene.fog = new THREE.Fog(0x060810, 15, 40);

const camera = new THREE.PerspectiveCamera(45, innerWidth / innerHeight, 0.1, 100);
camera.position.set(0, 6, 10);
camera.lookAt(0, 0, 0);

scene.add(new THREE.AmbientLight(0x334466, 1.5));
const dirLight = new THREE.DirectionalLight(0x8899ff, 2);
dirLight.position.set(5, 10, 5);
dirLight.castShadow = true;
scene.add(dirLight);
scene.add(new THREE.GridHelper(20, 20, 0x1a2240, 0x0d1120));

const TYPE_COLORS: Record<string, number> = {
  robot: 0x4488ff, conveyor: 0x44ff88, sensor: 0xffaa44, workpiece: 0xff4488,
};
const STATUS_EMISSIVE: Record<string, number> = {
  idle: 0x000000, active: 0x112244, error: 0x440000, offline: 0x222222,
};

const meshMap = new Map<string, THREE.Mesh>();

function getOrCreateMesh(obj: TwinObject): THREE.Mesh {
  if (meshMap.has(obj.objectId)) return meshMap.get(obj.objectId)!;
  let geo: THREE.BufferGeometry;
  if (obj.type === "robot") geo = new THREE.BoxGeometry(0.8, 1.0, 0.8);
  else if (obj.type === "conveyor") geo = new THREE.BoxGeometry(4, 0.2, 1);
  else if (obj.type === "sensor") geo = new THREE.SphereGeometry(0.3, 16, 16);
  else geo = new THREE.SphereGeometry(0.2, 8, 8);
  const mat = new THREE.MeshStandardMaterial({ color: TYPE_COLORS[obj.type] ?? 0xffffff, metalness: 0.4, roughness: 0.5 });
  const mesh = new THREE.Mesh(geo, mat);
  mesh.castShadow = true;
  mesh.receiveShadow = true;
  scene.add(mesh);
  meshMap.set(obj.objectId, mesh);
  return mesh;
}

function isSnapshot(value: unknown): value is TwinSceneSnapshot {
  const snap = value as Partial<TwinSceneSnapshot> | null;
  return typeof snap?.snapshotId === "string" && typeof snap.timestamp === "number" &&
    Array.isArray(snap.objects) && snap.objects.every(obj =>
      typeof obj?.objectId === "string" && typeof obj.label === "string" &&
      ["robot", "conveyor", "sensor", "workpiece"].includes(obj.type) &&
      ["idle", "active", "error", "offline"].includes(obj.status) &&
      [obj.position, obj.rotation].every(v => [v?.x, v?.y, v?.z].every(Number.isFinite)));
}

function applySnapshot(snap: TwinSceneSnapshot): void {
  for (const obj of snap.objects) {
    const mesh = getOrCreateMesh(obj);
    mesh.position.set(obj.position.x, obj.position.y, obj.position.z);
    mesh.rotation.set(obj.rotation.x, obj.rotation.y, obj.rotation.z);
    (mesh.material as THREE.MeshStandardMaterial).emissive.setHex(STATUS_EMISSIVE[obj.status] ?? 0x000000);
  }
}

window.addEventListener("resize", () => {
  camera.aspect = innerWidth / innerHeight;
  camera.updateProjectionMatrix();
  renderer.setSize(innerWidth, innerHeight);
});

let angle = 0;
function animate(): void {
  requestAnimationFrame(animate);
  angle += 0.005;
  camera.position.x = Math.sin(angle) * 10;
  camera.position.z = Math.cos(angle) * 10;
  camera.lookAt(0, 0, 0);
  renderer.render(scene, camera);
}
animate();

const token = tokenFromLocation() ?? "dev";
const bridge = new BrowserBridge({ url: bridgeUrlFromLocation(), appId: "twinoperator", role: "monitor", clientName: "Twin Operator 3D View", token });
bridge.onState((s) => { statusEl.textContent = s.kind === "ready" ? "ready / PC SIM" : s.kind; statusEl.className = s.kind === "ready" ? "connected" : ""; });
bridge.onMessage((env) => {
  if (env.type === "twin.entity" && typeof env.payload.entityId === "string") {
    statusEl.textContent = "PC SIM / 設備: " + env.payload.entityId.slice(0, 64);
  }
  if (env.type === "twin.snapshot" && isSnapshot(env.payload)) applySnapshot(env.payload);
});
bridge.start();
