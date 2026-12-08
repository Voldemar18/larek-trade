import * as THREE from 'three';
import { CityWorld } from './world.js';
import { PlayerController } from './player.js';
import { NpcManager } from './npc.js';
import { StoreInterior } from './interior.js';

const DAY_LENGTH_SECONDS = 300;
const SKY_TOP_DAY = new THREE.Color(0x5b9bd5);
const SKY_BOTTOM_DAY = new THREE.Color(0xbcd8ef);
const SKY_TOP_NIGHT = new THREE.Color(0x070b14);
const SKY_BOTTOM_NIGHT = new THREE.Color(0x1a2436);
const SKY_TOP_DUSK = new THREE.Color(0x2b3a5c);
const SKY_BOTTOM_DUSK = new THREE.Color(0xd08a5a);

const skyVertexShader = `
  varying vec3 vWorldPosition;
  void main() {
    vec4 worldPosition = modelMatrix * vec4(position, 1.0);
    vWorldPosition = worldPosition.xyz;
    gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
  }
`;

const skyFragmentShader = `
  uniform vec3 topColor;
  uniform vec3 bottomColor;
  uniform float offset;
  uniform float exponent;
  varying vec3 vWorldPosition;
  void main() {
    float h = normalize(vWorldPosition + vec3(0.0, offset, 0.0)).y;
    float t = pow(max(h, 0.0), exponent);
    gl_FragColor = vec4(mix(bottomColor, topColor, t), 1.0);
  }
`;

/**
 * Главный игровой контроллер: сцена, свет, цикл дня и ночи, цикл рендера,
 * взаимодействие с объектами и мини-карта.
 */
export class Game {
  constructor(canvas) {
    this.canvas = canvas;
    this.clock = new THREE.Clock();
    this.running = false;
    this.paused = false;
    this.dayTime = 0.30;
    this.time = 0;
    this.lastMinimapDraw = 0;
    this.nearest = null;
    this.onInteract = null;
    this.onStoreNear = null;
    this.playerPositionListener = null;
    this.insideStore = null;
    this.onInteriorChange = null;

    this.initRenderer();
    this.initScene();
    this.initLights();
  }

  initRenderer() {
    this.renderer = new THREE.WebGLRenderer({
      canvas: this.canvas,
      antialias: true,
      powerPreference: 'high-performance',
    });
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 1.8));
    this.renderer.setSize(window.innerWidth, window.innerHeight);
    this.renderer.shadowMap.enabled = true;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.05;

    this.handleResize = () => {
      this.camera.aspect = window.innerWidth / window.innerHeight;
      this.camera.updateProjectionMatrix();
      this.renderer.setSize(window.innerWidth, window.innerHeight);
    };
    window.addEventListener('resize', this.handleResize);
  }

  initScene() {
    this.scene = new THREE.Scene();
    this.scene.fog = new THREE.Fog(0x9fc4e0, 90, 330);

    this.camera = new THREE.PerspectiveCamera(
      58,
      window.innerWidth / window.innerHeight,
      0.1,
      900,
    );
    this.camera.position.set(0, 12, 18);

    this.skyUniforms = {
      topColor: { value: SKY_TOP_DAY.clone() },
      bottomColor: { value: SKY_BOTTOM_DAY.clone() },
      offset: { value: 12 },
      exponent: { value: 0.75 },
    };
    const skyGeometry = new THREE.SphereGeometry(500, 24, 16);
    const skyMaterial = new THREE.ShaderMaterial({
      uniforms: this.skyUniforms,
      vertexShader: skyVertexShader,
      fragmentShader: skyFragmentShader,
      side: THREE.BackSide,
      depthWrite: false,
    });
    this.sky = new THREE.Mesh(skyGeometry, skyMaterial);
    this.sky.frustumCulled = false;
    this.scene.add(this.sky);
  }

  initLights() {
    this.hemisphere = new THREE.HemisphereLight(0xbcd8ef, 0x3a4438, 0.85);
    this.scene.add(this.hemisphere);

    this.sun = new THREE.DirectionalLight(0xfff2d5, 2.1);
    this.sun.castShadow = true;
    this.sun.shadow.mapSize.set(2048, 2048);
    this.sun.shadow.camera.near = 1;
    this.sun.shadow.camera.far = 220;
    this.sun.shadow.camera.left = -80;
    this.sun.shadow.camera.right = 80;
    this.sun.shadow.camera.top = 80;
    this.sun.shadow.camera.bottom = -80;
    this.sun.shadow.bias = -0.0009;
    this.sun.shadow.normalBias = 0.03;
    this.scene.add(this.sun);
    this.sun.target = new THREE.Object3D();
    this.scene.add(this.sun.target);

    this.moon = new THREE.DirectionalLight(0x9fb8e0, 0.0);
    this.scene.add(this.moon);
  }

  loadCity(layout, spawn) {
    if (this.world) {
      this.world.dispose();
    }
    this.world = new CityWorld(this.scene);
    this.world.build(layout);

    if (!this.player) {
      this.player = new PlayerController(this.scene, this.camera, this.world, this.canvas);
      this.npc = new NpcManager(this.scene, this.world);
      this.npc.populate(74);
    } else {
      this.player.world = this.world;
      this.npc.world = this.world;
    }

    const startX = spawn?.x ?? layout.config?.spawnX ?? 0;
    const startZ = spawn?.z ?? layout.config?.spawnZ ?? 0;
    this.player.setPosition(startX, 0, startZ);
  }

  setStores(stores) {
    if (!this.world) return;
    this.stores = stores ?? [];
    this.npc.setStoreTargets(this.stores);
    this.syncStoreInteriors(this.stores);
    this.refreshStoreSigns();
  }

  refreshStoreSigns() {
    if (this.signGroup) {
      this.scene.remove(this.signGroup);
      this.signGroup.traverse((child) => {
        if (child.geometry) child.geometry.dispose();
        if (child.material) {
          const materials = Array.isArray(child.material) ? child.material : [child.material];
          materials.forEach((m) => m.dispose());
        }
      });
    }
    this.signGroup = new THREE.Group();
    this.scene.add(this.signGroup);

    for (const store of this.stores ?? []) {
      const building = this.world.buildingBoxes.find((b) => b.id === store.buildingId);
      if (!building) continue;

      const isOpen = store.status === 'OPEN';
      const color = isOpen ? 0x4cc9a0 : 0x8a3b3b;

      // Вывеска над входом
      const signGeometry = new THREE.BoxGeometry(6.4, 1.15, 0.24);
      const signMaterial = new THREE.MeshStandardMaterial({
        color,
        emissive: new THREE.Color(color),
        emissiveIntensity: isOpen ? 1.15 : 0.18,
        roughness: 0.5,
      });
      const sign = new THREE.Mesh(signGeometry, signMaterial);
      const signY = Math.min(building.height, 6.2) + 0.7;
      sign.position.set(building.x, signY, building.z + building.halfD + 0.16);
      this.signGroup.add(sign);

      // Подсветка входа
      const light = new THREE.PointLight(color, isOpen ? 3.2 : 0.4, 16, 2);
      light.position.set(building.x, 4.4, building.z + building.halfD + 1.2);
      this.signGroup.add(light);

      // Точка на мини-карте обрабатывается отдельно
    }
  }

  start() {
    this.running = true;
    this.clock.start();
    this.player?.setEnabled(true);
    this.loop();
  }

  stop() {
    this.running = false;
  }

  setPaused(paused) {
    this.paused = paused;
    this.player?.setEnabled(!paused);
  }

  loop = () => {
    if (!this.running) return;
    requestAnimationFrame(this.loop);

    const delta = Math.min(this.clock.getDelta(), 0.08);
    if (!this.paused) {
      this.time += delta;
      this.dayTime = (this.dayTime + delta / DAY_LENGTH_SECONDS) % 1;
      this.player?.update(delta);
      this.npc?.update(delta, this.time);
      this.updateDayNight();
      this.trackInterior();
      this.updateInteraction();
      this.updateShadowCamera();
      this.emitPosition();
    }

    this.world?.update(this.time, this.player?.position.x ?? 0, this.player?.position.z ?? 0);
    for (const interior of this.world?.interiors?.values() ?? []) {
      interior.update(this.time);
    }

    this.renderer.render(this.scene, this.camera);

    if (this.time - this.lastMinimapDraw > 0.12) {
      this.lastMinimapDraw = this.time;
      this.drawMinimap();
    }
  };

  updateDayNight() {
    // 0.0 — полночь, 0.25 — рассвет, 0.5 — полдень, 0.75 — закат
    const t = this.dayTime;
    const sunAngle = (t - 0.25) * Math.PI * 2;
    const sunHeight = Math.sin(sunAngle);
    const daylight = Math.max(0, Math.min(1, sunHeight * 1.5 + 0.28));

    const sunDistance = 150;
    this.sun.position.set(
      Math.cos(sunAngle) * sunDistance,
      Math.max(2, sunHeight * sunDistance),
      Math.sin(sunAngle) * 60,
    );
    this.sun.intensity = 2.3 * daylight;
    this.moon.position.set(-this.sun.position.x, Math.max(10, -sunHeight * 120), -this.sun.position.z);
    this.moon.intensity = 0.42 * (1 - daylight);

    this.hemisphere.intensity = 0.24 + 0.72 * daylight;

    const nightFactor = 1 - daylight;
    let top;
    let bottom;
    if (sunHeight > 0.28) {
      top = SKY_TOP_DAY;
      bottom = SKY_BOTTOM_DAY;
    } else if (sunHeight > -0.16) {
      const k = (sunHeight + 0.16) / 0.44;
      top = SKY_TOP_DUSK.clone().lerp(SKY_TOP_DAY, k);
      bottom = SKY_BOTTOM_DUSK.clone().lerp(SKY_BOTTOM_DAY, k);
    } else {
      top = SKY_TOP_NIGHT;
      bottom = SKY_BOTTOM_NIGHT;
    }

    this.skyUniforms.topColor.value.copy(top);
    this.skyUniforms.bottomColor.value.copy(bottom);

    const fogColor = bottom.clone().lerp(new THREE.Color(0x101722), nightFactor * 0.72);
    this.scene.fog.color.copy(fogColor);
    this.scene.fog.near = 70 + nightFactor * 20;
    this.scene.fog.far = 300 - nightFactor * 90;

    this.renderer.toneMappingExposure = 1.05 - nightFactor * 0.18;
    this.world?.setNightFactor(nightFactor);

    if (this.signGroup) {
      this.signGroup.traverse((child) => {
        if (child.isPointLight) {
          child.intensity = child.userData.baseIntensity ?? child.intensity;
        }
      });
    }
    this.nightFactor = nightFactor;
  }

  updateShadowCamera() {
    if (!this.player) return;
    this.sun.target.position.set(this.player.position.x, 0, this.player.position.z);
    this.sun.position.set(
      this.player.position.x + this.sun.position.x * 0.12,
      this.sun.position.y,
      this.player.position.z + this.sun.position.z * 0.12,
    );
    this.sun.target.updateMatrixWorld();
  }

  /** Определяет, в каком помещении находится игрок, и сообщает об изменении. */
  trackInterior() {
    if (!this.player || !this.world) return;
    const interior = this.world.interiorAt(this.player.position.x, this.player.position.z);
    const store = interior
      ? (this.stores ?? []).find((entry) => entry.buildingId === interior.building.id) ?? null
      : null;

    if (store && !this.insideStore) {
      this.enterInterior(store);
    } else if (!store && this.insideStore) {
      this.exitInterior();
    } else if (store && this.insideStore && store.id !== this.insideStore.id) {
      this.insideStore = store;
      this.onInteriorChange?.(store);
    }
  }

  updateInteraction() {
    if (!this.player) return;
    if (this.insideStore) {
      const interior = this.world?.interiors.get(this.insideStore.buildingId);
      const nearDoor = interior?.isNearDoor(this.player.position.x, this.player.position.z);
      const hint = nearDoor ? { kind: 'exit', name: 'Выйти на улицу' } : null;
      if (this.nearest !== hint) {
        this.nearest = hint;
        this.onStoreNear?.(hint);
      }
      return;
    }
    if (!this.world) return;
    const nearest = this.world.findNearestInteractable(
      this.player.position.x,
      this.player.position.z,
      13,
    );
    if (nearest !== this.nearest) {
      this.nearest = nearest;
      this.onStoreNear?.(nearest);
    }
  }

  emitPosition() {
    const payload = this.player?.consumePositionUpdate();
    if (payload && this.playerPositionListener) {
      this.playerPositionListener(payload);
    }
  }

  interact() {
    if (this.insideStore) {
      return this.interactInterior();
    }
    if (!this.nearest) return false;
    this.onInteract?.(this.nearest);
    return true;
  }

  drawMinimap() {
    const canvas = document.getElementById('minimap');
    if (!canvas || !this.world || !this.layoutData) return;
    const ctx = canvas.getContext('2d');
    const size = canvas.width;
    const worldSize = this.world.size;
    const scale = size / worldSize;
    const toX = (x) => (x + worldSize / 2) * scale;
    const toY = (z) => (z + worldSize / 2) * scale;

    ctx.clearRect(0, 0, size, size);
    ctx.fillStyle = '#10161f';
    ctx.fillRect(0, 0, size, size);

    // Районы
    for (const district of this.layoutData.districts) {
      ctx.fillStyle = `${district.colorHex}22`;
      ctx.fillRect(
        toX(district.minX),
        toY(district.minZ),
        (district.maxX - district.minX) * scale,
        (district.maxZ - district.minZ) * scale,
      );
      ctx.strokeStyle = `${district.colorHex}66`;
      ctx.lineWidth = 1;
      ctx.strokeRect(
        toX(district.minX),
        toY(district.minZ),
        (district.maxX - district.minX) * scale,
        (district.maxZ - district.minZ) * scale,
      );
    }

    // Дороги
    ctx.strokeStyle = 'rgba(150,165,185,0.28)';
    ctx.lineWidth = 4;
    for (const line of [-64, 0, 64]) {
      ctx.beginPath();
      ctx.moveTo(toX(line), 0);
      ctx.lineTo(toX(line), size);
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(0, toY(line));
      ctx.lineTo(size, toY(line));
      ctx.stroke();
    }

    // Здания
    for (const box of this.world.buildingBoxes) {
      const w = box.halfW * 2 * scale;
      const d = box.halfD * 2 * scale;
      const isSlot = this.layoutData.buildings.find((b) => b.id === box.id)?.businessSlot;
      ctx.fillStyle = isSlot ? 'rgba(88,166,255,0.55)' : 'rgba(120,135,155,0.42)';
      ctx.fillRect(toX(box.x) - w / 2, toY(box.z) - d / 2, w, d);
    }

    // Магазины игрока
    for (const store of this.stores ?? []) {
      ctx.beginPath();
      ctx.arc(toX(store.x), toY(store.z), 4.2, 0, Math.PI * 2);
      ctx.fillStyle = store.status === 'OPEN' ? '#4cc9a0' : '#f07178';
      ctx.fill();
      ctx.strokeStyle = '#04140f';
      ctx.lineWidth = 1.4;
      ctx.stroke();
    }

    // Игрок
    const px = toX(this.player.position.x);
    const py = toY(this.player.position.z);
    ctx.save();
    ctx.translate(px, py);
    ctx.rotate(-this.player.yaw);
    ctx.beginPath();
    ctx.moveTo(0, -7);
    ctx.lineTo(5, 5);
    ctx.lineTo(0, 2);
    ctx.lineTo(-5, 5);
    ctx.closePath();
    ctx.fillStyle = '#ffd166';
    ctx.fill();
    ctx.strokeStyle = '#1a1a1a';
    ctx.lineWidth = 1;
    ctx.stroke();
    ctx.restore();
  }

  setLayoutData(layout) {
    this.layoutData = layout;
  }

  /**
   * Строит интерьеры для магазинов игрока прямо внутри зданий
   * и регистрирует их стены (с дверным проёмом) в коллизиях.
   */
  syncStoreInteriors(stores) {
    if (!this.world) return;
    const known = new Set();
    for (const store of stores ?? []) {
      if (!store.buildingId) continue;
      const building = this.world.buildingBoxes.find((b) => b.id === store.buildingId);
      if (!building) continue;
      known.add(building.id);
      if (!this.world.interiors.has(building.id)) {
        const interior = new StoreInterior(this.world, building);
        interior.setActive(true);
        this.world.registerInterior(interior);
      }
    }
    for (const buildingId of [...this.world.interiors.keys()]) {
      if (!known.has(buildingId)) {
        this.world.unregisterInterior(buildingId);
      }
    }
  }

  /** Обновляет обстановку внутри конкретного магазина. */
  setStoreFixtures(storeId, fixtures) {
    const store = (this.stores ?? []).find((entry) => entry.id === storeId);
    if (!store || !this.world) return;
    const interior = this.world.interiors.get(store.buildingId);
    if (interior) {
      interior.setActive(true);
      interior.setFixtures(fixtures ?? []);
    }
  }

  /**
   * Игрок вошёл в магазин через дверь. Ничего не телепортируется:
   * город остаётся на месте, камера подстраивается под помещение.
   */
  enterInterior(store) {
    this.insideStore = store;
    this.player.cameraDistance = 5.2;
    this.player.pitch = 0.16;
    this.player.updateCamera(0);
    this.onInteriorChange?.(store);
  }

  /** Игрок вышел из помещения на улицу. */
  exitInterior() {
    if (!this.insideStore) return null;
    const store = this.insideStore;
    this.insideStore = null;
    this.player.cameraDistance = 9.5;
    this.player.pitch = 0.24;
    this.player.updateCamera(0);
    this.onInteriorChange?.(null);
    return store;
  }

  /** Телепорт к входу магазина (снаружи, перед дверью). */
  teleportToStore(store) {
    if (!store || !this.player || !this.world) return false;
    const building = this.world.buildingBoxes.find((b) => b.id === store.buildingId);
    if (!building) return false;
    this.player.setPosition(building.x, 0, building.z + building.halfD + 3.2);
    this.player.yaw = Math.PI;
    this.player.pitch = 0.24;
    this.player.cameraDistance = 9.5;
    this.player.updateCamera(0);
    this.player.positionDirty = true;
    return true;
  }

  /** Телепорт внутрь магазина (за дверью). */
  teleportInsideStore(store) {
    if (!store || !this.player || !this.world) return false;
    const interior = this.world.interiors.get(store.buildingId);
    if (!interior) return false;
    const spawn = interior.spawnPoint();
    this.player.setPosition(spawn.x, 0, spawn.z);
    this.player.yaw = Math.PI;
    this.player.updateCamera(0);
    this.player.positionDirty = true;
    return true;
  }

  /** Игрок находится внутри помещения. */
  isInsideInterior() {
    return Boolean(this.insideStore);
  }

  /** Взаимодействие внутри магазина: выход через дверь. */
  interactInterior() {
    if (!this.insideStore || !this.player || !this.world) return false;
    const interior = this.world.interiors.get(this.insideStore.buildingId);
    if (interior?.isNearDoor(this.player.position.x, this.player.position.z)) {
      this.onInteract?.({ kind: 'exit', name: 'Выйти на улицу' });
      return true;
    }
    return false;
  }

  getClockLabel() {
    const totalMinutes = Math.floor(this.dayTime * 24 * 60);
    const hours = Math.floor(totalMinutes / 60) % 24;
    const minutes = totalMinutes % 60;
    return `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}`;
  }

  dispose() {
    this.stop();
    window.removeEventListener('resize', this.handleResize);
    this.player?.dispose();
    this.npc?.dispose();
    this.world?.dispose();
    this.renderer.dispose();
  }
}
