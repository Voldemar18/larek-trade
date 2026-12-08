import * as THREE from 'three';

const SHIRT_COLORS = [0xc0574f, 0x4f7fc0, 0x6b9c5f, 0xc09a4f, 0x8f6bb0, 0x4fa8a8, 0xb0b0b0, 0xd07a4f];
const PANTS_COLORS = [0x2f3a4a, 0x3d3a34, 0x26303c, 0x4a4038];

/**
 * Живой город: пешеходы, которые ходят по улицам, и покупатели,
 * которые стягиваются к работающим магазинам игрока.
 *
 * Поведение намеренно простое: навигация по «коридорам» улиц,
 * случайная смена цели, пауза у витрин. Это дёшево по CPU и выглядит живо.
 */
export class NpcManager {
  constructor(scene, world) {
    this.scene = scene;
    this.world = world;
    this.npcs = [];
    this.group = new THREE.Group();
    this.group.name = 'npc';
    scene.add(this.group);

    this.roadLines = [-64, 0, 64];
    this.spawnRadius = (world.size ?? 240) / 2 - 12;
    this.storeTargets = [];
    this.random = mulberry32(90210);

    this.bodyGeometry = new THREE.CapsuleGeometry(0.26, 0.5, 3, 8);
    this.headGeometry = new THREE.SphereGeometry(0.17, 10, 8);
    this.legGeometry = new THREE.CapsuleGeometry(0.085, 0.42, 3, 6);
    this.shadowGeometry = new THREE.CircleGeometry(0.34, 10);
    this.shadowMaterial = new THREE.MeshBasicMaterial({
      color: 0x000000,
      transparent: true,
      opacity: 0.22,
      depthWrite: false,
    });

    this.bodyMaterials = SHIRT_COLORS.map(
      (color) => new THREE.MeshStandardMaterial({ color, roughness: 0.85 }),
    );
    this.pantsMaterials = PANTS_COLORS.map(
      (color) => new THREE.MeshStandardMaterial({ color, roughness: 0.9 }),
    );
    this.skinMaterials = [0xe0b090, 0xc99a72, 0xa87d5a, 0xf0c8a8].map(
      (color) => new THREE.MeshStandardMaterial({ color, roughness: 0.8 }),
    );
  }

  setStoreTargets(stores) {
    this.storeTargets = (stores ?? [])
      .filter((store) => store.status === 'OPEN')
      .map((store) => ({ x: store.x, z: store.z, id: store.id }));
  }

  populate(count = 72) {
    for (let i = 0; i < count; i++) {
      this.spawn();
    }
  }

  spawn() {
    const spawn = this.pickRoadPoint();
    const npc = this.createNpcMesh();
    npc.position.set(spawn.x, 0, spawn.z);
    this.group.add(npc);
    const entry = {
      mesh: npc,
      target: this.pickRoadPoint(),
      speed: 1.8 + this.random() * 1.9,
      phase: this.random() * Math.PI * 2,
      state: 'walking',
      linger: 0,
      storeId: null,
      leftLeg: null,
      rightLeg: null,
      baseY: 0,
    };
    entry.leftLeg = npc.userData.leftLeg;
    entry.rightLeg = npc.userData.rightLeg;
    this.npcs.push(entry);
  }

  createNpcMesh() {
    const group = new THREE.Group();
    const bodyMaterial = this.bodyMaterials[Math.floor(this.random() * this.bodyMaterials.length)];
    const pantsMaterial = this.pantsMaterials[Math.floor(this.random() * this.pantsMaterials.length)];
    const skinMaterial = this.skinMaterials[Math.floor(this.random() * this.skinMaterials.length)];
    const scale = 0.92 + this.random() * 0.2;

    const body = new THREE.Mesh(this.bodyGeometry, bodyMaterial);
    body.position.y = 1.0;
    body.castShadow = true;
    group.add(body);

    const head = new THREE.Mesh(this.headGeometry, skinMaterial);
    head.position.y = 1.5;
    head.castShadow = true;
    group.add(head);

    const leftLeg = new THREE.Mesh(this.legGeometry, pantsMaterial);
    leftLeg.position.set(-0.11, 0.42, 0);
    leftLeg.castShadow = true;
    group.add(leftLeg);

    const rightLeg = new THREE.Mesh(this.legGeometry, pantsMaterial);
    rightLeg.position.set(0.11, 0.42, 0);
    rightLeg.castShadow = true;
    group.add(rightLeg);

    const shadow = new THREE.Mesh(this.shadowGeometry, this.shadowMaterial);
    shadow.rotation.x = -Math.PI / 2;
    shadow.position.y = 0.02;
    group.add(shadow);

    group.scale.setScalar(scale);
    group.userData.leftLeg = leftLeg;
    group.userData.rightLeg = rightLeg;
    return group;
  }

  pickRoadPoint() {
    const line = this.roadLines[Math.floor(this.random() * this.roadLines.length)];
    const along = (this.random() - 0.5) * 2 * this.spawnRadius;
    const lateral = (this.random() > 0.5 ? 1 : -1) * (1.5 + this.random() * 6);
    // Половина пешеходов идёт по вертикальной улице, половина — по горизонтальной
    return this.random() > 0.5
      ? { x: line + lateral, z: along }
      : { x: along, z: line + lateral };
  }

  /** Точка рядом со входом в магазин. */
  pickStorePoint(store) {
    const angle = this.random() * Math.PI * 2;
    const radius = 5 + this.random() * 4;
    return {
      x: store.x + Math.cos(angle) * radius,
      z: store.z + Math.sin(angle) * radius,
    };
  }

  update(delta, time) {
    const dt = Math.min(delta, 0.05);
    for (const npc of this.npcs) {
      let target = npc.target;

      if (npc.state === 'lingering') {
        npc.linger -= dt;
        if (npc.linger <= 0) {
          npc.state = 'walking';
          npc.target = this.pickRoadPoint();
          npc.storeId = null;
        }
        // Небольшое топтание на месте
        npc.mesh.position.y = Math.abs(Math.sin(time * 2 + npc.phase)) * 0.02;
        npc.mesh.userData.leftLeg.rotation.x = 0;
        npc.mesh.userData.rightLeg.rotation.x = 0;
        continue;
      }

      // Иногда покупатель направляется к магазину игрока
      if (npc.state === 'walking' && this.storeTargets.length > 0 && this.random() < 0.0012) {
        const store = this.storeTargets[Math.floor(this.random() * this.storeTargets.length)];
        npc.target = this.pickStorePoint(store);
        npc.state = 'to-store';
        npc.storeId = store.id;
      }

      const dx = target.x - npc.mesh.position.x;
      const dz = target.z - npc.mesh.position.z;
      const distance = Math.hypot(dx, dz);

      if (distance < 1.4) {
        if (npc.state === 'to-store') {
          npc.state = 'lingering';
          npc.linger = 2.5 + this.random() * 5;
        } else {
          npc.target = this.pickRoadPoint();
        }
        continue;
      }

      const step = npc.speed * dt;
      const nx = npc.mesh.position.x + (dx / distance) * step;
      const nz = npc.mesh.position.z + (dz / distance) * step;
      const resolved = this.world.resolveCollision(nx, nz, 0.4);
      npc.mesh.position.x = resolved.x;
      npc.mesh.position.z = resolved.z;

      // Разворот в сторону движения
      const targetYaw = Math.atan2(dx, dz);
      let diff = targetYaw - npc.mesh.rotation.y;
      while (diff > Math.PI) diff -= Math.PI * 2;
      while (diff < -Math.PI) diff += Math.PI * 2;
      npc.mesh.rotation.y += diff * Math.min(1, dt * 6);

      npc.phase += dt * npc.speed * 3.4;
      const swing = Math.sin(npc.phase) * 0.55;
      npc.mesh.userData.leftLeg.rotation.x = swing;
      npc.mesh.userData.rightLeg.rotation.x = -swing;
      npc.mesh.position.y = Math.abs(Math.sin(npc.phase)) * 0.035;
    }
  }

  /** Число NPC рядом с магазином — используется для визуальной активности. */
  countNear(x, z, radius = 16) {
    let count = 0;
    for (const npc of this.npcs) {
      const dx = npc.mesh.position.x - x;
      const dz = npc.mesh.position.z - z;
      if (dx * dx + dz * dz < radius * radius) count++;
    }
    return count;
  }

  dispose() {
    this.scene.remove(this.group);
    this.group.traverse((child) => {
      if (child.geometry) child.geometry.dispose();
    });
    this.bodyMaterials.forEach((m) => m.dispose());
    this.pantsMaterials.forEach((m) => m.dispose());
    this.skinMaterials.forEach((m) => m.dispose());
    this.shadowMaterial.dispose();
  }
}

function mulberry32(seed) {
  let a = seed >>> 0;
  return function random() {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
