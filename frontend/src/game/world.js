import * as THREE from 'three';

const ROAD_COLOR = 0x2b2f36;
const ROAD_LINE = 0xd8d2b8;
const SIDEWALK_COLOR = 0x6d6f74;
const GRASS_COLOR = 0x3f5a3a;
const GROUND_COLOR = 0x2f3a30;

/** Кэш материалов фасадов: один материал на сочетание «цвет + сетка окон». */
const facadeCache = new Map();
const roofCache = new Map();

/**
 * Процедурная текстура фасада: базовый цвет, сетка окон и лёгкий шум.
 * Такой подход даёт «дорогой» вид без внешних моделей и текстур.
 */
function facadeTexture(color, cols, rows, lit) {
  const key = `${color}_${cols}_${rows}_${lit}`;
  if (facadeCache.has(key)) return facadeCache.get(key);

  const cell = 32;
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(64, cols * cell);
  canvas.height = Math.max(64, rows * cell);
  const ctx = canvas.getContext('2d');

  ctx.fillStyle = color;
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  // Небольшой вертикальный градиент для объёма
  const gradient = ctx.createLinearGradient(0, 0, 0, canvas.height);
  gradient.addColorStop(0, 'rgba(255,255,255,0.10)');
  gradient.addColorStop(0.55, 'rgba(255,255,255,0.0)');
  gradient.addColorStop(1, 'rgba(0,0,0,0.22)');
  ctx.fillStyle = gradient;
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  const winW = cell * 0.46;
  const winH = cell * 0.52;
  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      const x = c * cell + (cell - winW) / 2;
      const y = r * cell + (cell - winH) / 2;
      const warm = ((r * 31 + c * 17) % 7) === 0;
      if (lit && warm) {
        ctx.fillStyle = 'rgba(255, 216, 140, 0.92)';
      } else {
        ctx.fillStyle = 'rgba(22, 28, 38, 0.82)';
      }
      ctx.fillRect(x, y, winW, winH);
      ctx.strokeStyle = 'rgba(0,0,0,0.30)';
      ctx.lineWidth = 1.4;
      ctx.strokeRect(x, y, winW, winH);
    }
  }

  const texture = new THREE.CanvasTexture(canvas);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.anisotropy = 4;
  facadeCache.set(key, texture);
  return texture;
}

function roofMaterial(color) {
  if (roofCache.has(color)) return roofCache.get(color);
  const material = new THREE.MeshStandardMaterial({
    color: new THREE.Color(color).multiplyScalar(0.72),
    roughness: 0.92,
    metalness: 0.05,
  });
  roofCache.set(color, material);
  return material;
}

function makeBuildingMaterials(color, cols, rows, lit) {
  const texture = facadeTexture(color, cols, rows, lit);
  const side = new THREE.MeshStandardMaterial({
    map: texture,
    roughness: 0.78,
    metalness: 0.08,
  });
  const roof = roofMaterial(color);
  // Порядок граней BoxGeometry: +X, -X, +Y, -Y, +Z, -Z
  return [side, side, roof, roof, side, side];
}

/** Общая геометрия для всех зданий: единичный куб, масштабируется под размер. */
const unitBox = new THREE.BoxGeometry(1, 1, 1);

export class CityWorld {
  constructor(scene) {
    this.scene = scene;
    this.group = new THREE.Group();
    this.group.name = 'city';
    scene.add(this.group);

    this.buildings = [];
    this.buildingBoxes = [];
    this.interactables = [];
    this.slotMarkers = [];
    this.lamps = [];
    this.treeMeshes = [];
    this.roadSegments = [];
    this.districts = [];
    this.config = null;
    this.size = 260;
    /** Интерьеры магазинов игрока: buildingId -> StoreInterior. */
    this.interiors = new Map();
    this.interiorBuildingIds = new Set();
  }

  /**
   * Регистрирует интерьер магазина. После регистрации здание перестаёт быть
   * сплошным блоком: его стены с дверным проёмом учитываются через интерьер,
   * поэтому игрок может войти в дверь.
   */
  registerInterior(interior) {
    this.interiors.set(interior.building.id, interior);
    this.interiorBuildingIds.add(interior.building.id);
  }

  unregisterInterior(buildingId) {
    const interior = this.interiors.get(buildingId);
    if (interior) {
      interior.dispose();
      this.interiors.delete(buildingId);
    }
    this.interiorBuildingIds.delete(buildingId);
  }

  /** Интерьер, в котором находится точка, либо null. */
  interiorAt(x, z) {
    for (const interior of this.interiors.values()) {
      if (interior.contains(x, z)) return interior;
    }
    return null;
  }

  build(layout) {
    this.layout = layout;
    this.districts = layout.districts;
    this.config = layout.config;
    this.size = layout.config?.size ?? 260;

    this.buildGround();
    this.buildRoads();
    this.buildBuildings(layout.buildings);
    this.buildProps();
  }

  buildGround() {
    const half = this.size / 2;
    const groundGeometry = new THREE.PlaneGeometry(this.size + 80, this.size + 80);
    const groundMaterial = new THREE.MeshStandardMaterial({
      color: GROUND_COLOR,
      roughness: 1,
    });
    const ground = new THREE.Mesh(groundGeometry, groundMaterial);
    ground.rotation.x = -Math.PI / 2;
    ground.position.y = -0.02;
    ground.receiveShadow = true;
    ground.name = 'ground';
    this.group.add(ground);

    // Газоны по краям города
    const grassGeometry = new THREE.PlaneGeometry(this.size, this.size);
    const grassMaterial = new THREE.MeshStandardMaterial({ color: GRASS_COLOR, roughness: 1 });
    const grass = new THREE.Mesh(grassGeometry, grassMaterial);
    grass.rotation.x = -Math.PI / 2;
    grass.position.y = 0;
    grass.receiveShadow = true;
    this.group.add(grass);
  }

  buildRoads() {
    const roads = [-64, 0, 64];
    const roadWidth = this.config?.roadWidth ?? 16;
    const sidewalkWidth = this.config?.sidewalkWidth ?? 4;
    const half = this.size / 2;

    const roadMaterial = new THREE.MeshStandardMaterial({ color: ROAD_COLOR, roughness: 0.95 });
    const sidewalkMaterial = new THREE.MeshStandardMaterial({ color: SIDEWALK_COLOR, roughness: 0.9 });
    const lineMaterial = new THREE.MeshStandardMaterial({
      color: ROAD_LINE,
      roughness: 0.7,
      emissive: new THREE.Color(ROAD_LINE),
      emissiveIntensity: 0.04,
    });

    const addStrip = (w, d, x, z, material, y = 0.03) => {
      const mesh = new THREE.Mesh(new THREE.PlaneGeometry(w, d), material);
      mesh.rotation.x = -Math.PI / 2;
      mesh.position.set(x, y, z);
      mesh.receiveShadow = true;
      this.group.add(mesh);
      return mesh;
    };

    for (const position of roads) {
      // Вертикальная дорога
      addStrip(roadWidth, this.size, position, 0, roadMaterial, 0.03);
      // Горизонтальная дорога
      addStrip(this.size, roadWidth, 0, position, roadMaterial, 0.03);
      // Тротуары
      addStrip(sidewalkWidth, this.size, position - roadWidth / 2 - sidewalkWidth / 2, 0, sidewalkMaterial, 0.05);
      addStrip(sidewalkWidth, this.size, position + roadWidth / 2 + sidewalkWidth / 2, 0, sidewalkMaterial, 0.05);
      addStrip(this.size, sidewalkWidth, 0, position - roadWidth / 2 - sidewalkWidth / 2, sidewalkMaterial, 0.05);
      addStrip(this.size, sidewalkWidth, 0, position + roadWidth / 2 + sidewalkWidth / 2, sidewalkMaterial, 0.05);
    }

    // Разметка: прерывистая осевая линия
    const dashLength = 4;
    const dashGap = 6;
    for (const position of roads) {
      for (let offset = -half; offset < half; offset += dashLength + dashGap) {
        addStrip(0.35, dashLength, position, offset + dashLength / 2, lineMaterial, 0.045);
        addStrip(dashLength, 0.35, offset + dashLength / 2, position, lineMaterial, 0.045);
      }
    }

    // Перекрёстки — разметка «зебра»
    for (const rx of roads) {
      for (const rz of roads) {
        for (let i = -3; i <= 3; i++) {
          addStrip(roadWidth * 0.9, 0.55, rx, rz + i * 1.7, lineMaterial, 0.048);
          addStrip(0.55, roadWidth * 0.9, rx + i * 1.7, rz, lineMaterial, 0.048);
        }
      }
    }
  }

  buildBuildings(buildings) {
    const windowsLit = true;
    for (const data of buildings) {
      const width = Math.max(2, data.width);
      const depth = Math.max(2, data.depth);
      const height = Math.max(0.4, data.height);

      const cols = Math.max(2, Math.round(width / 3.4));
      const rows = Math.max(2, Math.round(height / 3.6));
      const materials = makeBuildingMaterials(data.color ?? '#9aa4b2', cols, rows, windowsLit);

      const mesh = new THREE.Mesh(unitBox, materials);
      mesh.position.set(data.x, height / 2, data.z);
      mesh.scale.set(width, height, depth);
      mesh.rotation.y = data.rotation ?? 0;
      mesh.castShadow = height > 1;
      mesh.receiveShadow = true;
      mesh.userData.building = data;
      mesh.name = `building-${data.id}`;
      this.group.add(mesh);

      this.buildings.push(mesh);
      this.buildingBoxes.push({
        id: data.id,
        x: data.x,
        z: data.z,
        halfW: width / 2,
        halfD: depth / 2,
        height,
        type: data.type,
      });

      if (data.businessSlot) {
        this.addSlotMarker(data);
      }
      if (data.interactive) {
        this.interactables.push({
          id: data.id,
          kind: data.businessSlot ? 'slot' : 'building',
          type: data.type,
          name: data.name,
          x: data.x,
          z: data.z,
          radius: Math.max(width, depth) / 2 + 6,
          data,
        });
      }

      // Крыша-надстройка для разнообразия силуэта
      if (height > 8 && (data.type === 'OFFICE' || data.type === 'RESIDENTIAL' || data.type === 'MALL')) {
        const capHeight = Math.min(3.2, height * 0.12);
        const cap = new THREE.Mesh(unitBox, roofMaterial(data.color ?? '#9aa4b2'));
        cap.position.set(data.x, height + capHeight / 2, data.z);
        cap.scale.set(width * 0.55, capHeight, depth * 0.55);
        cap.castShadow = true;
        cap.receiveShadow = true;
        this.group.add(cap);
      }
    }
  }

  addSlotMarker(data) {
    const color = data.storeId ? 0x4cc9a0 : 0x58a6ff;
    const ringGeometry = new THREE.RingGeometry(4.2, 5.2, 28);
    const ringMaterial = new THREE.MeshBasicMaterial({
      color,
      transparent: true,
      opacity: 0.55,
      side: THREE.DoubleSide,
    });
    const ring = new THREE.Mesh(ringGeometry, ringMaterial);
    ring.rotation.x = -Math.PI / 2;
    ring.position.set(data.x, 0.09, data.z);
    ring.name = `slot-ring-${data.id}`;
    this.group.add(ring);

    // Вертикальный луч-маркер
    const beamHeight = 9;
    const beamGeometry = new THREE.CylinderGeometry(0.45, 0.45, beamHeight, 8, 1, true);
    const beamMaterial = new THREE.MeshBasicMaterial({
      color,
      transparent: true,
      opacity: 0.16,
      side: THREE.DoubleSide,
    });
    const beam = new THREE.Mesh(beamGeometry, beamMaterial);
    beam.position.set(data.x, beamHeight / 2, data.z);
    this.group.add(beam);

    this.slotMarkers.push({ ring, beam, data, baseColor: color });
  }

  buildProps() {
    const rand = mulberry32(1337);
    const half = this.size / 2 - 8;

    // Деревья вдоль тротуаров
    const trunkGeometry = new THREE.CylinderGeometry(0.28, 0.36, 2.6, 6);
    const crownGeometry = new THREE.ConeGeometry(2.2, 5.4, 7);
    const trunkMaterial = new THREE.MeshStandardMaterial({ color: 0x5a4534, roughness: 1 });
    const crownMaterials = [
      new THREE.MeshStandardMaterial({ color: 0x3d6b3a, roughness: 0.95 }),
      new THREE.MeshStandardMaterial({ color: 0x4a7d44, roughness: 0.95 }),
      new THREE.MeshStandardMaterial({ color: 0x35603a, roughness: 0.95 }),
    ];

    const roadLines = [-64, 0, 64];
    let treeCount = 0;
    for (const line of roadLines) {
      for (let p = -half; p < half; p += 13) {
        if (rand() > 0.55) continue;
        const side = rand() > 0.5 ? 1 : -1;
        const offset = side * (10.5 + rand() * 1.6);
        const x = line + offset;
        const z = p + rand() * 4;
        if (Math.abs(x) > half || Math.abs(z) > half) continue;
        if (this.overlapsBuilding(x, z, 2.4)) continue;
        this.addTree(x, z, trunkGeometry, crownGeometry, trunkMaterial,
          crownMaterials[Math.floor(rand() * crownMaterials.length)], rand);
        treeCount++;
        if (treeCount > 90) break;
      }
    }

    // Фонари
    const poleGeometry = new THREE.CylinderGeometry(0.14, 0.18, 6.4, 6);
    const headGeometry = new THREE.SphereGeometry(0.42, 10, 8);
    const poleMaterial = new THREE.MeshStandardMaterial({ color: 0x3b4048, roughness: 0.6, metalness: 0.4 });
    const headMaterial = new THREE.MeshStandardMaterial({
      color: 0xfff0c0,
      emissive: new THREE.Color(0xffe08a),
      emissiveIntensity: 0.35,
      roughness: 0.4,
    });

    for (const line of roadLines) {
      for (let p = -half + 6; p < half; p += 26) {
        for (const side of [-1, 1]) {
          const x = line + side * (11.4);
          const z = p;
          if (Math.abs(x) > half) continue;
          if (this.overlapsBuilding(x, z, 1.2)) continue;
          const pole = new THREE.Mesh(poleGeometry, poleMaterial);
          pole.position.set(x, 3.2, z);
          pole.castShadow = true;
          this.group.add(pole);
          const head = new THREE.Mesh(headGeometry, headMaterial);
          head.position.set(x, 6.5, z);
          this.group.add(head);
          this.lamps.push(head);
        }
      }
    }

    // Лавочки в парковой зоне
    const benchGeometry = new THREE.BoxGeometry(2.6, 0.22, 0.8);
    const benchMaterial = new THREE.MeshStandardMaterial({ color: 0x6b4f36, roughness: 0.9 });
    for (let i = 0; i < 22; i++) {
      const x = -110 + rand() * 220;
      const z = -110 + rand() * 220;
      if (this.overlapsBuilding(x, z, 2)) continue;
      if (this.onRoad(x, z)) continue;
      const bench = new THREE.Mesh(benchGeometry, benchMaterial);
      bench.position.set(x, 0.55, z);
      bench.rotation.y = rand() * Math.PI;
      bench.castShadow = true;
      this.group.add(bench);
    }

    // Припаркованные автомобили
    const carBody = new THREE.BoxGeometry(2.0, 1.0, 4.2);
    const carTop = new THREE.BoxGeometry(1.7, 0.75, 2.2);
    const carColors = [0xb04a4a, 0x3f6ea8, 0xcfc7b4, 0x37414d, 0x8a7f4a];
    for (let i = 0; i < 26; i++) {
      const line = roadLines[Math.floor(rand() * roadLines.length)];
      const p = -110 + rand() * 220;
      const side = rand() > 0.5 ? 1 : -1;
      const x = line + side * 8.4;
      const z = p;
      if (this.overlapsBuilding(x, z, 2.6)) continue;
      const color = carColors[Math.floor(rand() * carColors.length)];
      const material = new THREE.MeshStandardMaterial({ color, roughness: 0.55, metalness: 0.35 });
      const car = new THREE.Group();
      const body = new THREE.Mesh(carBody, material);
      body.position.y = 0.62;
      body.castShadow = true;
      car.add(body);
      const top = new THREE.Mesh(carTop, material);
      top.position.set(0, 1.45, -0.2);
      top.castShadow = true;
      car.add(top);
      car.position.set(x, 0, z);
      car.rotation.y = rand() > 0.5 ? 0 : Math.PI / 2;
      this.group.add(car);
    }
  }

  addTree(x, z, trunkGeometry, crownGeometry, trunkMaterial, crownMaterial, rand) {
    const scale = 0.75 + rand() * 0.6;
    const tree = new THREE.Group();
    const trunk = new THREE.Mesh(trunkGeometry, trunkMaterial);
    trunk.position.y = 1.3 * scale;
    trunk.scale.setScalar(scale);
    trunk.castShadow = true;
    tree.add(trunk);
    const crown = new THREE.Mesh(crownGeometry, crownMaterial);
    crown.position.y = (2.6 + 2.4) * scale;
    crown.scale.setScalar(scale);
    crown.castShadow = true;
    tree.add(crown);
    tree.position.set(x, 0, z);
    this.group.add(tree);
    this.treeMeshes.push(tree);
  }

  overlapsBuilding(x, z, radius) {
    for (const box of this.buildingBoxes) {
      if (Math.abs(x - box.x) < box.halfW + radius && Math.abs(z - box.z) < box.halfD + radius) {
        return true;
      }
    }
    return false;
  }

  onRoad(x, z, margin = 2) {
    const roadWidth = this.config?.roadWidth ?? 16;
    for (const line of [-64, 0, 64]) {
      if (Math.abs(x - line) < roadWidth / 2 + margin) return true;
      if (Math.abs(z - line) < roadWidth / 2 + margin) return true;
    }
    return false;
  }

  /**
   * Разрешение коллизий: выталкивает точку из AABB зданий.
   * Выполняется несколько проходов, чтобы не остаться внутри соседнего здания.
   *
   * Здания, у которых построен интерьер магазина, пропускаются: их стены
   * (с дверным проёмом) уже учтены отдельно, поэтому игрок может пройти
   * в дверь, но не сквозь стену.
   */
  resolveCollision(x, z, radius = 0.85) {
    let px = x;
    let pz = z;
    for (let pass = 0; pass < 3; pass++) {
      let moved = false;
      for (const box of this.buildingBoxes) {
        if (box.height < 0.8) continue;
        if (this.interiorBuildingIds?.has(box.id)) continue;
        const minX = box.x - box.halfW - radius;
        const maxX = box.x + box.halfW + radius;
        const minZ = box.z - box.halfD - radius;
        const maxZ = box.z + box.halfD + radius;
        if (px > minX && px < maxX && pz > minZ && pz < maxZ) {
          const dxLeft = px - minX;
          const dxRight = maxX - px;
          const dzTop = pz - minZ;
          const dzBottom = maxZ - pz;
          const minPenetration = Math.min(dxLeft, dxRight, dzTop, dzBottom);
          if (minPenetration === dxLeft) px = minX;
          else if (minPenetration === dxRight) px = maxX;
          else if (minPenetration === dzTop) pz = minZ;
          else pz = maxZ;
          moved = true;
        }
      }
      // Стены и мебель интерьеров магазинов
      for (const interior of this.interiors?.values() ?? []) {
        for (const box of interior.boxes) {
          const minX = box.x - box.halfW - radius;
          const maxX = box.x + box.halfW + radius;
          const minZ = box.z - box.halfD - radius;
          const maxZ = box.z + box.halfD + radius;
          if (px > minX && px < maxX && pz > minZ && pz < maxZ) {
            const dxLeft = px - minX;
            const dxRight = maxX - px;
            const dzTop = pz - minZ;
            const dzBottom = maxZ - pz;
            const minPenetration = Math.min(dxLeft, dxRight, dzTop, dzBottom);
            if (minPenetration === dxLeft) px = minX;
            else if (minPenetration === dxRight) px = maxX;
            else if (minPenetration === dzTop) pz = minZ;
            else pz = maxZ;
            moved = true;
          }
        }
      }
      if (!moved) break;
    }
    const limit = this.size / 2 - 4;
    px = Math.max(-limit, Math.min(limit, px));
    pz = Math.max(-limit, Math.min(limit, pz));
    return { x: px, z: pz };
  }

  /** Находится ли точка внутри какого-либо здания (с учётом радиуса). */
  isInsideBuilding(x, z, radius = 0) {
    for (const box of this.buildingBoxes) {
      if (box.height < 0.8) continue;
      if (Math.abs(x - box.x) < box.halfW + radius && Math.abs(z - box.z) < box.halfD + radius) {
        return true;
      }
    }
    return false;
  }

  /** Ближайший интерактивный объект в радиусе взаимодействия. */
  findNearestInteractable(x, z, maxDistance = 12) {
    let best = null;
    let bestDistance = Infinity;
    for (const item of this.interactables) {
      const dx = item.x - x;
      const dz = item.z - z;
      const distance = Math.sqrt(dx * dx + dz * dz);
      const threshold = Math.min(maxDistance, item.radius);
      if (distance < threshold && distance < bestDistance) {
        best = item;
        bestDistance = distance;
      }
    }
    return best;
  }

  /** Обновление маркеров: пульсация и цвет по состоянию. */
  update(time, playerX, playerZ, playerId) {
    const pulse = 0.45 + 0.28 * Math.sin(time * 2.4);
    for (const marker of this.slotMarkers) {
      marker.ring.material.opacity = pulse;
      marker.beam.material.opacity = 0.10 + 0.10 * Math.sin(time * 2.4);
      const dx = marker.data.x - playerX;
      const dz = marker.data.z - playerZ;
      const near = dx * dx + dz * dz < 400;
      const scale = near ? 1.06 : 1.0;
      marker.ring.scale.setScalar(scale);
    }
  }

  /** Ночная подсветка окон и фонарей. */
  setNightFactor(factor) {
    for (const lamp of this.lamps) {
      lamp.material.emissiveIntensity = 0.15 + 2.4 * factor;
    }
  }

  dispose() {
    this.scene.remove(this.group);
    this.group.traverse((child) => {
      if (child.geometry) child.geometry.dispose();
      if (child.material) {
        const materials = Array.isArray(child.material) ? child.material : [child.material];
        materials.forEach((m) => {
          if (m.map) m.map.dispose();
          m.dispose();
        });
      }
    });
    facadeCache.clear();
    roofCache.clear();
  }
}

/** Детерминированный генератор случайных чисел (mulberry32). */
export function mulberry32(seed) {
  let a = seed >>> 0;
  return function random() {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
