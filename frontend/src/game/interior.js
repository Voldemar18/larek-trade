import * as THREE from 'three';

/**
 * Внутреннее пространство магазина.
 *
 * Комната строится отдельно от города и размещается далеко в стороне,
 * поэтому при входе игрока достаточно скрыть город и показать интерьер.
 * Игрок ходит по торговому залу, обстановка (полки, холодильники, касса)
 * расставляется по слотам, купленным через панель обустройства.
 */
export class InteriorWorld {
  constructor(scene) {
    this.scene = scene;
    this.group = new THREE.Group();
    this.group.name = 'interior';
    this.group.visible = false;
    scene.add(this.group);

    this.origin = new THREE.Vector3(2000, 0, 0);
    this.width = 22;
    this.depth = 16;
    this.wallHeight = 4.2;
    this.size = 40;
    this.boxes = [];
    this.fixtureMeshes = [];
    this.lights = [];
    this.store = null;
    this.active = false;
    this.time = 0;

    this.floorColor = 0x6b5a45;
    this.wallColor = 0xd8d2c4;
  }

  /** Строит интерьер под конкретный магазин и список обстановки. */
  build(store, fixtures, districtColor) {
    this.clear();
    this.store = store;
    this.active = true;
    this.floorColor = new THREE.Color(districtColor ?? '#6b5a45').multiplyScalar(0.55).getHex();
    this.group.visible = true;
    this.group.position.copy(this.origin);

    this.buildShell();
    this.buildFixtures(fixtures ?? []);
    this.buildLighting();
    return this;
  }

  clear() {
    for (const child of [...this.group.children]) {
      this.group.remove(child);
      child.traverse((node) => {
        if (node.geometry) node.geometry.dispose();
        if (node.material) {
          const materials = Array.isArray(node.material) ? node.material : [node.material];
          materials.forEach((m) => {
            if (m.map) m.map.dispose();
            m.dispose();
          });
        }
      });
    }
    this.boxes = [];
    this.fixtureMeshes = [];
    this.lights = [];
    this.active = false;
    this.group.visible = false;
  }

  buildShell() {
    const halfW = this.width / 2;
    const halfD = this.depth / 2;

    // Пол с плиткой
    const floorTexture = this.makeFloorTexture();
    const floorMaterial = new THREE.MeshStandardMaterial({
      map: floorTexture,
      color: this.floorColor,
      roughness: 0.85,
    });
    const floor = new THREE.Mesh(new THREE.PlaneGeometry(this.width, this.depth), floorMaterial);
    floor.rotation.x = -Math.PI / 2;
    floor.receiveShadow = true;
    this.group.add(floor);

    // Потолок
    const ceilingMaterial = new THREE.MeshStandardMaterial({ color: 0x2b2f36, roughness: 0.95 });
    const ceiling = new THREE.Mesh(new THREE.PlaneGeometry(this.width, this.depth), ceilingMaterial);
    ceiling.rotation.x = Math.PI / 2;
    ceiling.position.y = this.wallHeight;
    this.group.add(ceiling);

    // Стены
    const wallMaterial = new THREE.MeshStandardMaterial({ color: this.wallColor, roughness: 0.9 });
    const wallThickness = 0.3;

    const back = new THREE.Mesh(new THREE.BoxGeometry(this.width, this.wallHeight, wallThickness), wallMaterial);
    back.position.set(0, this.wallHeight / 2, -halfD);
    back.receiveShadow = true;
    back.castShadow = true;
    this.group.add(back);
    this.boxes.push({ x: 0, z: -halfD, halfW: this.width / 2, halfD: wallThickness / 2, height: this.wallHeight });

    const left = new THREE.Mesh(new THREE.BoxGeometry(wallThickness, this.wallHeight, this.depth), wallMaterial);
    left.position.set(-halfW, this.wallHeight / 2, 0);
    left.receiveShadow = true;
    left.castShadow = true;
    this.group.add(left);
    this.boxes.push({ x: -halfW, z: 0, halfW: wallThickness / 2, halfD: this.depth / 2, height: this.wallHeight });

    const right = new THREE.Mesh(new THREE.BoxGeometry(wallThickness, this.wallHeight, this.depth), wallMaterial);
    right.position.set(halfW, this.wallHeight / 2, 0);
    right.receiveShadow = true;
    right.castShadow = true;
    this.group.add(right);
    this.boxes.push({ x: halfW, z: 0, halfW: wallThickness / 2, halfD: this.depth / 2, height: this.wallHeight });

    // Передняя стена с проёмом двери по центру
    const doorWidth = 3.2;
    const sideWidth = (this.width - doorWidth) / 2;
    for (const sign of [-1, 1]) {
      const segment = new THREE.Mesh(
        new THREE.BoxGeometry(sideWidth, this.wallHeight, wallThickness),
        wallMaterial,
      );
      segment.position.set(sign * (doorWidth / 2 + sideWidth / 2), this.wallHeight / 2, halfD);
      segment.receiveShadow = true;
      segment.castShadow = true;
      this.group.add(segment);
      this.boxes.push({
        x: segment.position.x,
        z: halfD,
        halfW: sideWidth / 2,
        halfD: wallThickness / 2,
        height: this.wallHeight,
      });
    }
    // Перемычка над дверью
    const lintel = new THREE.Mesh(
      new THREE.BoxGeometry(doorWidth, this.wallHeight - 2.8, wallThickness),
      wallMaterial,
    );
    lintel.position.set(0, this.wallHeight - (this.wallHeight - 2.8) / 2, halfD);
    this.group.add(lintel);

    // Дверь: тёмный проём и подсвеченная рамка
    const doorway = new THREE.Mesh(
      new THREE.PlaneGeometry(doorWidth, 2.8),
      new THREE.MeshStandardMaterial({
        color: 0x9fc4e0,
        emissive: new THREE.Color(0x9fc4e0),
        emissiveIntensity: 0.45,
        roughness: 0.4,
      }),
    );
    doorway.position.set(0, 1.4, halfD + 0.02);
    this.group.add(doorway);
    this.doorway = doorway;

    // Указатель выхода
    const exitSign = new THREE.Mesh(
      new THREE.BoxGeometry(2.4, 0.6, 0.12),
      new THREE.MeshStandardMaterial({
        color: 0x4cc9a0,
        emissive: new THREE.Color(0x4cc9a0),
        emissiveIntensity: 1.3,
        roughness: 0.5,
      }),
    );
    exitSign.position.set(0, 3.3, halfD - 0.25);
    this.group.add(exitSign);
  }

  makeFloorTexture() {
    const canvas = document.createElement('canvas');
    canvas.width = 256;
    canvas.height = 256;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, 256, 256);
    ctx.strokeStyle = 'rgba(0,0,0,0.16)';
    ctx.lineWidth = 3;
    const cell = 64;
    for (let x = 0; x <= 256; x += cell) {
      ctx.beginPath();
      ctx.moveTo(x, 0);
      ctx.lineTo(x, 256);
      ctx.stroke();
    }
    for (let y = 0; y <= 256; y += cell) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(256, y);
      ctx.stroke();
    }
    const texture = new THREE.CanvasTexture(canvas);
    texture.wrapS = THREE.RepeatWrapping;
    texture.wrapT = THREE.RepeatWrapping;
    texture.repeat.set(5, 4);
    texture.colorSpace = THREE.SRGBColorSpace;
    return texture;
  }

  buildLighting() {
    const ambient = new THREE.PointLight(0xfff4e0, 1.5, 30, 2);
    ambient.position.set(0, this.wallHeight - 0.6, 0);
    this.group.add(ambient);
    this.lights.push(ambient);

    for (const x of [-6, 6]) {
      const light = new THREE.PointLight(0xffffff, 0.9, 22, 2);
      light.position.set(x, this.wallHeight - 0.8, 0);
      this.group.add(light);
      this.lights.push(light);

      const lampMesh = new THREE.Mesh(
        new THREE.BoxGeometry(2.6, 0.12, 0.9),
        new THREE.MeshStandardMaterial({
          color: 0xfff6dd,
          emissive: new THREE.Color(0xfff0c0),
          emissiveIntensity: 1.4,
          roughness: 0.4,
        }),
      );
      lampMesh.position.set(x, this.wallHeight - 0.15, 0);
      this.group.add(lampMesh);
    }
  }

  /**
   * Расстановка обстановки по слотам. Слоты идут вдоль стен,
   * поэтому зал остаётся проходимым по центру.
   */
  slotPosition(slotIndex) {
    const halfW = this.width / 2;
    const halfD = this.depth / 2;
    const along = Math.floor(slotIndex / 8);
    const index = slotIndex % 8;
    const step = 2.0;

    switch (along % 4) {
      case 0: // левая стена
        return { x: -halfW + 1.0, z: -halfD + 3 + index * step, rotation: Math.PI / 2 };
      case 1: // правая стена
        return { x: halfW - 1.0, z: -halfD + 3 + index * step, rotation: -Math.PI / 2 };
      case 2: // задняя стена
        return { x: -halfW + 3 + index * step * 1.1, z: -halfD + 1.0, rotation: 0 };
      default: // середина зала
        return { x: -halfW + 4 + index * step, z: halfD - 4, rotation: Math.PI };
    }
  }

  buildFixtures(fixtures) {
    const sorted = [...fixtures].sort((a, b) => a.slotIndex - b.slotIndex);
    for (const fixture of sorted) {
      const slot = this.slotPosition(fixture.slotIndex);
      this.addFixtureMesh(fixture, slot);
    }
    // Прилавок у входа есть всегда
    this.addCounterAt(0, this.depth / 2 - 3.2);
  }

  addFixtureMesh(fixture, slot) {
    const group = new THREE.Group();
    group.position.set(slot.x, 0, slot.z);
    group.rotation.y = slot.rotation ?? 0;

    let halfW = 1.0;
    let halfD = 0.5;
    let blocking = true;

    switch (fixture.type) {
      case 'SHELF': {
        halfW = 1.25;
        halfD = 0.45;
        const frameMaterial = new THREE.MeshStandardMaterial({ color: 0x8a7355, roughness: 0.75 });
        const back = new THREE.Mesh(new THREE.BoxGeometry(2.5, 2.2, 0.16), frameMaterial);
        back.position.set(0, 1.1, -0.32);
        back.castShadow = true;
        group.add(back);
        for (let i = 0; i < 4; i++) {
          const board = new THREE.Mesh(new THREE.BoxGeometry(2.5, 0.09, 0.8), frameMaterial);
          board.position.set(0, 0.35 + i * 0.55, 0);
          board.castShadow = true;
          board.receiveShadow = true;
          group.add(board);
          // Товары на полке
          for (let g = 0; g < 4; g++) {
            const boxColor = [0xd9534f, 0x5bc0de, 0x5cb85c, 0xf0ad4e, 0x9b59b6][(i + g) % 5];
            const goods = new THREE.Mesh(
              new THREE.BoxGeometry(0.32, 0.32, 0.3),
              new THREE.MeshStandardMaterial({ color: boxColor, roughness: 0.7 }),
            );
            goods.position.set(-0.9 + g * 0.6, 0.35 + i * 0.55 + 0.21, 0.05);
            goods.castShadow = true;
            group.add(goods);
          }
        }
        break;
      }
      case 'FRIDGE': {
        halfW = 0.75;
        halfD = 0.55;
        const bodyMaterial = new THREE.MeshStandardMaterial({
          color: 0xd9e6f2,
          roughness: 0.28,
          metalness: 0.35,
        });
        const body = new THREE.Mesh(new THREE.BoxGeometry(1.4, 2.4, 1.0), bodyMaterial);
        body.position.y = 1.2;
        body.castShadow = true;
        group.add(body);
        const glass = new THREE.Mesh(
          new THREE.PlaneGeometry(1.15, 2.0),
          new THREE.MeshStandardMaterial({
            color: 0x9fd8f0,
            emissive: new THREE.Color(0x9fd8f0),
            emissiveIntensity: 0.7,
            transparent: true,
            opacity: 0.75,
            roughness: 0.15,
          }),
        );
        glass.position.set(0, 1.25, 0.52);
        group.add(glass);
        break;
      }
      case 'COUNTER': {
        halfW = 1.4;
        halfD = 0.6;
        const counterMaterial = new THREE.MeshStandardMaterial({ color: 0x5a4632, roughness: 0.7 });
        const base = new THREE.Mesh(new THREE.BoxGeometry(2.8, 1.05, 1.1), counterMaterial);
        base.position.y = 0.52;
        base.castShadow = true;
        base.receiveShadow = true;
        group.add(base);
        const top = new THREE.Mesh(
          new THREE.BoxGeometry(3.0, 0.12, 1.25),
          new THREE.MeshStandardMaterial({ color: 0x2f3a48, roughness: 0.35, metalness: 0.4 }),
        );
        top.position.y = 1.1;
        top.castShadow = true;
        group.add(top);
        // Кассовый аппарат
        const register = new THREE.Mesh(
          new THREE.BoxGeometry(0.6, 0.4, 0.5),
          new THREE.MeshStandardMaterial({
            color: 0x4cc9a0,
            emissive: new THREE.Color(0x4cc9a0),
            emissiveIntensity: 0.5,
            roughness: 0.5,
          }),
        );
        register.position.set(0.7, 1.35, 0);
        group.add(register);
        break;
      }
      case 'LIGHT': {
        blocking = false;
        const lamp = new THREE.Mesh(
          new THREE.BoxGeometry(2.2, 0.14, 0.8),
          new THREE.MeshStandardMaterial({
            color: 0xfff6dd,
            emissive: new THREE.Color(0xffe9a8),
            emissiveIntensity: 1.8,
            roughness: 0.4,
          }),
        );
        lamp.position.set(0, this.wallHeight - 0.2, 0);
        group.add(lamp);
        const glow = new THREE.PointLight(0xfff0c0, 1.1, 14, 2);
        glow.position.set(0, this.wallHeight - 0.5, 0);
        group.add(glow);
        break;
      }
      case 'DECOR': {
        halfW = 0.6;
        halfD = 0.6;
        // Растение в кадке
        const pot = new THREE.Mesh(
          new THREE.CylinderGeometry(0.42, 0.32, 0.6, 10),
          new THREE.MeshStandardMaterial({ color: 0xa35a3a, roughness: 0.85 }),
        );
        pot.position.y = 0.3;
        pot.castShadow = true;
        group.add(pot);
        const leaves = new THREE.Mesh(
          new THREE.ConeGeometry(0.75, 1.5, 8),
          new THREE.MeshStandardMaterial({ color: 0x3f7a44, roughness: 0.9 }),
        );
        leaves.position.y = 1.35;
        leaves.castShadow = true;
        group.add(leaves);
        break;
      }
      case 'WAREHOUSE_RACK': {
        halfW = 1.25;
        halfD = 0.55;
        const metal = new THREE.MeshStandardMaterial({ color: 0x7c8794, roughness: 0.5, metalness: 0.55 });
        for (const x of [-1.1, 1.1]) {
          const post = new THREE.Mesh(new THREE.BoxGeometry(0.12, 2.6, 0.12), metal);
          post.position.set(x, 1.3, 0);
          post.castShadow = true;
          group.add(post);
        }
        for (let i = 0; i < 4; i++) {
          const board = new THREE.Mesh(new THREE.BoxGeometry(2.4, 0.1, 1.0), metal);
          board.position.set(0, 0.5 + i * 0.65, 0);
          board.castShadow = true;
          board.receiveShadow = true;
          group.add(board);
          const crate = new THREE.Mesh(
            new THREE.BoxGeometry(0.85, 0.5, 0.7),
            new THREE.MeshStandardMaterial({ color: 0xa9885e, roughness: 0.9 }),
          );
          crate.position.set(-0.6 + (i % 2) * 1.1, 0.5 + i * 0.65 + 0.3, 0);
          crate.castShadow = true;
          group.add(crate);
        }
        break;
      }
      default: {
        const box = new THREE.Mesh(
          new THREE.BoxGeometry(1.6, 1.6, 1.0),
          new THREE.MeshStandardMaterial({ color: 0x9aa4b2, roughness: 0.8 }),
        );
        box.position.y = 0.8;
        box.castShadow = true;
        group.add(box);
      }
    }

    group.userData.fixture = fixture;
    this.group.add(group);
    this.fixtureMeshes.push(group);

    if (blocking) {
      this.boxes.push({
        x: this.origin.x + slot.x,
        z: this.origin.z + slot.z,
        halfW: halfW + 0.1,
        halfD: halfD + 0.1,
        height: 2,
      });
    }
  }

  addCounterAt(localX, localZ) {
    const counter = new THREE.Group();
    counter.position.set(localX, 0, localZ);
    const base = new THREE.Mesh(
      new THREE.BoxGeometry(3.4, 1.05, 1.1),
      new THREE.MeshStandardMaterial({ color: 0x5a4632, roughness: 0.7 }),
    );
    base.position.y = 0.52;
    base.castShadow = true;
    base.receiveShadow = true;
    counter.add(base);
    const top = new THREE.Mesh(
      new THREE.BoxGeometry(3.6, 0.12, 1.25),
      new THREE.MeshStandardMaterial({ color: 0x2f3a48, roughness: 0.35, metalness: 0.4 }),
    );
    top.position.y = 1.1;
    top.castShadow = true;
    counter.add(top);
    this.group.add(counter);
    this.boxes.push({
      x: this.origin.x + localX,
      z: this.origin.z + localZ,
      halfW: 1.8,
      halfD: 0.62,
      height: 1.2,
    });
  }

  /** Точка появления внутри магазина — у входа. */
  spawnPoint() {
    return { x: this.origin.x, z: this.origin.z + this.depth / 2 - 1.8 };
  }

  /** Находится ли позиция рядом с дверью (для выхода). */
  isNearDoor(x, z) {
    const localX = x - this.origin.x;
    const localZ = z - this.origin.z;
    return Math.abs(localX) < 2.4 && localZ > this.depth / 2 - 3.0;
  }

  /** Коллизии внутри помещения: стены и обстановка. */
  resolveCollision(x, z, radius = 0.85) {
    let px = x;
    let pz = z;
    for (let pass = 0; pass < 3; pass++) {
      let moved = false;
      for (const box of this.boxes) {
        const minX = box.x - box.halfW - radius;
        const maxX = box.x + box.halfW + radius;
        const minZ = box.z - box.halfD - radius;
        const maxZ = box.z + box.halfD + radius;
        if (px > minX && px < maxX && pz > minZ && pz < maxZ) {
          const dxLeft = px - minX;
          const dxRight = maxX - px;
          const dzTop = pz - minZ;
          const dzBottom = maxZ - pz;
          const min = Math.min(dxLeft, dxRight, dzTop, dzBottom);
          if (min === dxLeft) px = minX;
          else if (min === dxRight) px = maxX;
          else if (min === dzTop) pz = minZ;
          else pz = maxZ;
          moved = true;
        }
      }
      if (!moved) break;
    }
    return { x: px, z: pz };
  }

  isInsideBuilding() {
    return false;
  }

  findNearestInteractable() {
    return null;
  }

  update(time) {
    this.time = time;
    if (!this.active) return;
    if (this.doorway) {
      this.doorway.material.emissiveIntensity = 0.35 + 0.2 * Math.sin(time * 2.2);
    }
  }

  dispose() {
    this.clear();
    this.scene.remove(this.group);
  }
}
