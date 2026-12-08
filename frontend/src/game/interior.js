import * as THREE from 'three';
import { layoutFixtures, roomOf } from './interior-layout.js';

/**
 * Интерьер магазина, встроенный в само здание.
 *
 * Это не отдельная сцена и не «другое измерение»: комната строится прямо внутри
 * объёма здания в мировых координатах. Игрок входит через дверной проём на
 * фасаде, видит улицу через дверь, а город продолжает рендериться вокруг.
 *
 * Обстановка расставляется по зонам: каждый тип предмета получает свою стену
 * или участок, поэтому мебель не пересекается и не выходит за стены.
 */
export class StoreInterior {
  constructor(world, building) {
    this.world = world;
    this.building = building;
    this.group = new THREE.Group();
    this.group.name = `interior-${building.id}`;
    world.group.add(this.group);

    this.boxes = [];
    this.fixtures = [];
    this.active = false;
    this.visible = false;

    // Геометрия помещения: отступ от внешних стен здания
    this.wallThickness = 0.35;
    this.innerHalfW = Math.max(3.0, building.halfW - this.wallThickness);
    this.innerHalfD = Math.max(3.0, building.halfD - this.wallThickness);
    this.floorY = 0.06;
    this.ceilingY = Math.max(2.9, Math.min(building.height - 0.4, 4.6));

    // Дверной проём на фасаде (+Z)
    this.doorWidth = 2.6;
    this.doorHeight = 2.5;
    this.doorZ = building.z + building.halfD;

    this.buildShell();
    this.group.visible = false;
  }

  /* ------------------------------------------------------------------ */
  /*  Оболочка помещения                                                */
  /* ------------------------------------------------------------------ */

  buildShell() {
    const b = this.building;
    const floorMaterial = new THREE.MeshStandardMaterial({
      map: this.makeFloorTexture(),
      color: 0x9a8b78,
      roughness: 0.85,
    });
    const floor = new THREE.Mesh(
      new THREE.PlaneGeometry(this.innerHalfW * 2, this.innerHalfD * 2),
      floorMaterial,
    );
    floor.rotation.x = -Math.PI / 2;
    floor.position.set(b.x, this.floorY, b.z);
    floor.receiveShadow = true;
    this.group.add(floor);

    // Потолок и лампы
    const ceiling = new THREE.Mesh(
      new THREE.PlaneGeometry(this.innerHalfW * 2, this.innerHalfD * 2),
      new THREE.MeshStandardMaterial({ color: 0x3a3f47, roughness: 0.95, side: THREE.DoubleSide }),
    );
    ceiling.rotation.x = Math.PI / 2;
    ceiling.position.set(b.x, this.ceilingY, b.z);
    this.group.add(ceiling);

    // Внутренние стены (чуть внутри фасада, чтобы не совпадать с внешними)
    const wallMaterial = new THREE.MeshStandardMaterial({
      color: 0xd6d0c2,
      roughness: 0.92,
      side: THREE.DoubleSide,
    });
    const t = this.wallThickness;

    // Задняя стена
    this.addWall(b.x, b.z - b.halfD + t / 2, this.innerHalfW * 2, t, wallMaterial, 'z');
    // Левая и правая
    this.addWall(b.x - b.halfW + t / 2, b.z, t, this.innerHalfD * 2, wallMaterial, 'x');
    this.addWall(b.x + b.halfW - t / 2, b.z, t, this.innerHalfD * 2, wallMaterial, 'x');

    // Фасадная стена с проёмом
    const frontZ = b.z + b.halfD - t / 2;
    const sideWidth = Math.max(0.5, this.innerHalfW - this.doorWidth / 2);
    for (const sign of [-1, 1]) {
      this.addWall(
        b.x + sign * (this.doorWidth / 2 + sideWidth / 2),
        frontZ,
        sideWidth,
        t,
        wallMaterial,
        'z',
      );
    }
    // Перемычка над дверью: визуальная, коллизий не создаёт
    const lintelHeight = Math.max(0.2, this.ceilingY - this.doorHeight);
    const lintel = new THREE.Mesh(
      new THREE.BoxGeometry(this.doorWidth, lintelHeight, t),
      wallMaterial,
    );
    lintel.position.set(b.x, this.doorHeight + lintelHeight / 2, frontZ);
    lintel.castShadow = true;
    this.group.add(lintel);

    // Дверная рама и подсветка входа
    const frameMaterial = new THREE.MeshStandardMaterial({
      color: 0x4cc9a0,
      emissive: new THREE.Color(0x4cc9a0),
      emissiveIntensity: 1.1,
      roughness: 0.5,
    });
    for (const sign of [-1, 1]) {
      const post = new THREE.Mesh(new THREE.BoxGeometry(0.16, this.doorHeight, 0.22), frameMaterial);
      post.position.set(b.x + sign * (this.doorWidth / 2), this.doorHeight / 2, frontZ);
      this.group.add(post);
    }
    const top = new THREE.Mesh(new THREE.BoxGeometry(this.doorWidth + 0.3, 0.16, 0.22), frameMaterial);
    top.position.set(b.x, this.doorHeight, frontZ);
    this.group.add(top);

    // Уличный навес над входом
    const awning = new THREE.Mesh(
      new THREE.BoxGeometry(this.doorWidth + 1.4, 0.12, 1.6),
      new THREE.MeshStandardMaterial({ color: 0x2f9e78, roughness: 0.7 }),
    );
    awning.position.set(b.x, this.doorHeight + 0.55, this.doorZ + 0.7);
    awning.castShadow = true;
    this.group.add(awning);

    // Свет внутри
    const light = new THREE.PointLight(0xfff2d8, 1.6, Math.max(12, this.innerHalfW * 3), 2);
    light.position.set(b.x, this.ceilingY - 0.35, b.z);
    this.group.add(light);
    this.interiorLight = light;

    // Свет у входа снаружи
    const entryLight = new THREE.PointLight(0x9fe8cf, 0.9, 10, 2);
    entryLight.position.set(b.x, this.doorHeight + 0.3, this.doorZ + 0.8);
    this.group.add(entryLight);
  }

  addWall(x, z, width, depth, material, axis) {
    const geometry = axis === 'z'
      ? new THREE.BoxGeometry(width, this.ceilingY, depth)
      : new THREE.BoxGeometry(depth, this.ceilingY, width);
    const mesh = new THREE.Mesh(geometry, material);
    mesh.position.set(x, this.ceilingY / 2, z);
    mesh.castShadow = true;
    mesh.receiveShadow = true;
    this.group.add(mesh);

    this.boxes.push({
      x,
      z,
      halfW: (axis === 'z' ? width : depth) / 2,
      halfD: (axis === 'z' ? depth : width) / 2,
      height: this.ceilingY,
    });
  }

  makeFloorTexture() {
    const canvas = document.createElement('canvas');
    canvas.width = 128;
    canvas.height = 128;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, 128, 128);
    ctx.strokeStyle = 'rgba(0,0,0,0.14)';
    ctx.lineWidth = 3;
    for (let i = 0; i <= 128; i += 32) {
      ctx.beginPath();
      ctx.moveTo(i, 0);
      ctx.lineTo(i, 128);
      ctx.stroke();
      ctx.beginPath();
      ctx.moveTo(0, i);
      ctx.lineTo(128, i);
      ctx.stroke();
    }
    const texture = new THREE.CanvasTexture(canvas);
    texture.wrapS = THREE.RepeatWrapping;
    texture.wrapT = THREE.RepeatWrapping;
    texture.repeat.set(4, 3);
    texture.colorSpace = THREE.SRGBColorSpace;
    return texture;
  }

  /* ------------------------------------------------------------------ */
  /*  Расстановка обстановки по зонам                                   */
  /* ------------------------------------------------------------------ */

  /**
   * Габариты предметов. Используются и для отрисовки, и для проверки
   * занятости места, поэтому мебель никогда не пересекается.
   */
  /** Перестраивает обстановку по текущему списку купленных предметов. */
  setFixtures(fixtures) {
    for (const child of [...this.group.children]) {
      if (child.userData.isFixture) {
        this.group.remove(child);
        child.traverse((node) => {
          if (node.geometry) node.geometry.dispose();
          if (node.material) {
            const materials = Array.isArray(node.material) ? node.material : [node.material];
            materials.forEach((m) => m.dispose());
          }
        });
      }
    }
    this.boxes = this.boxes.filter((box) => !box.isFixture);
    this.fixtures = [];

    // Вся геометрия расстановки вынесена в чистый модуль interior-layout.js
    const room = roomOf(this.building);
    this.room = room;
    const { placed, skipped } = layoutFixtures(fixtures ?? [], room);

    for (const item of placed) {
      this.addFixture(item.fixture, item);
      this.fixtures.push(item.fixture);
    }
    this.skippedFixtures = skipped;
    this.group.visible = this.active;
  }

  /** Свободные места под обстановку ещё есть. */
  hasFreeSpace() {
    return !this.skippedFixtures || this.skippedFixtures.length === 0;
  }
  addFixture(fixture, slot) {
    const group = new THREE.Group();
    group.userData.isFixture = true;
    group.position.set(slot.x, 0, slot.z);
    group.rotation.y = slot.rotation ?? 0;
    group.userData.fixture = fixture;

    // Габариты приходят из модуля расстановки — совпадают с проверкой пересечений
    const halfW = slot.halfW ?? 0.8;
    const halfD = slot.halfD ?? 0.5;
    let blocking = !slot.onCeiling;

    switch (fixture.type) {
      case 'SHELF': {
        const frame = new THREE.MeshStandardMaterial({ color: 0x8a7355, roughness: 0.75 });
        const back = new THREE.Mesh(new THREE.BoxGeometry(2.5, 2.1, 0.14), frame);
        back.position.set(0, 1.05, -0.3);
        back.castShadow = true;
        group.add(back);
        for (let i = 0; i < 4; i++) {
          const board = new THREE.Mesh(new THREE.BoxGeometry(2.5, 0.08, 0.72), frame);
          board.position.set(0, 0.32 + i * 0.52, 0);
          board.castShadow = true;
          board.receiveShadow = true;
          group.add(board);
          for (let g = 0; g < 4; g++) {
            const goods = new THREE.Mesh(
              new THREE.BoxGeometry(0.3, 0.3, 0.28),
              new THREE.MeshStandardMaterial({
                color: [0xd9534f, 0x5bc0de, 0x5cb85c, 0xf0ad4e, 0x9b59b6][(i + g) % 5],
                roughness: 0.7,
              }),
            );
            goods.position.set(-0.86 + g * 0.57, 0.32 + i * 0.52 + 0.2, 0.05);
            goods.castShadow = true;
            group.add(goods);
          }
        }
        break;
      }
      case 'FRIDGE': {
        const body = new THREE.Mesh(
          new THREE.BoxGeometry(1.35, 2.2, 0.95),
          new THREE.MeshStandardMaterial({ color: 0xd9e6f2, roughness: 0.28, metalness: 0.35 }),
        );
        body.position.y = 1.1;
        body.castShadow = true;
        group.add(body);
        const glass = new THREE.Mesh(
          new THREE.PlaneGeometry(1.1, 1.85),
          new THREE.MeshStandardMaterial({
            color: 0x9fd8f0,
            emissive: new THREE.Color(0x9fd8f0),
            emissiveIntensity: 0.65,
            transparent: true,
            opacity: 0.72,
            roughness: 0.15,
          }),
        );
        glass.position.set(0, 1.15, 0.49);
        group.add(glass);
        break;
      }
      case 'COUNTER': {
        const base = new THREE.Mesh(
          new THREE.BoxGeometry(2.8, 1.02, 1.05),
          new THREE.MeshStandardMaterial({ color: 0x5a4632, roughness: 0.7 }),
        );
        base.position.y = 0.51;
        base.castShadow = true;
        base.receiveShadow = true;
        group.add(base);
        const top = new THREE.Mesh(
          new THREE.BoxGeometry(2.95, 0.11, 1.18),
          new THREE.MeshStandardMaterial({ color: 0x2f3a48, roughness: 0.35, metalness: 0.4 }),
        );
        top.position.y = 1.08;
        top.castShadow = true;
        group.add(top);
        const register = new THREE.Mesh(
          new THREE.BoxGeometry(0.55, 0.38, 0.45),
          new THREE.MeshStandardMaterial({
            color: 0x4cc9a0,
            emissive: new THREE.Color(0x4cc9a0),
            emissiveIntensity: 0.5,
            roughness: 0.5,
          }),
        );
        register.position.set(0.75, 1.33, 0);
        group.add(register);
        break;
      }
      case 'LIGHT': {
        const lamp = new THREE.Mesh(
          new THREE.BoxGeometry(2.0, 0.12, 0.7),
          new THREE.MeshStandardMaterial({
            color: 0xfff6dd,
            emissive: new THREE.Color(0xffe9a8),
            emissiveIntensity: 1.7,
            roughness: 0.4,
          }),
        );
        lamp.position.y = this.ceilingY - 0.18;
        group.add(lamp);
        const glow = new THREE.PointLight(0xfff0c0, 0.85, 11, 2);
        glow.position.y = this.ceilingY - 0.45;
        group.add(glow);
        blocking = false;
        break;
      }
      case 'DECOR': {
        const pot = new THREE.Mesh(
          new THREE.CylinderGeometry(0.4, 0.3, 0.55, 10),
          new THREE.MeshStandardMaterial({ color: 0xa35a3a, roughness: 0.85 }),
        );
        pot.position.y = 0.28;
        pot.castShadow = true;
        group.add(pot);
        const leaves = new THREE.Mesh(
          new THREE.ConeGeometry(0.7, 1.4, 8),
          new THREE.MeshStandardMaterial({ color: 0x3f7a44, roughness: 0.9 }),
        );
        leaves.position.y = 1.25;
        leaves.castShadow = true;
        group.add(leaves);
        break;
      }
      case 'WAREHOUSE_RACK': {
        const metal = new THREE.MeshStandardMaterial({ color: 0x7c8794, roughness: 0.5, metalness: 0.55 });
        for (const x of [-1.05, 1.05]) {
          const post = new THREE.Mesh(new THREE.BoxGeometry(0.1, 2.4, 0.1), metal);
          post.position.set(x, 1.2, 0);
          post.castShadow = true;
          group.add(post);
        }
        for (let i = 0; i < 4; i++) {
          const board = new THREE.Mesh(new THREE.BoxGeometry(2.3, 0.09, 0.92), metal);
          board.position.set(0, 0.45 + i * 0.6, 0);
          board.castShadow = true;
          board.receiveShadow = true;
          group.add(board);
          const crate = new THREE.Mesh(
            new THREE.BoxGeometry(0.8, 0.45, 0.65),
            new THREE.MeshStandardMaterial({ color: 0xa9885e, roughness: 0.9 }),
          );
          crate.position.set(-0.55 + (i % 2) * 1.0, 0.45 + i * 0.6 + 0.27, 0);
          crate.castShadow = true;
          group.add(crate);
        }
        break;
      }
      default: {
        const box = new THREE.Mesh(
          new THREE.BoxGeometry(1.5, 1.5, 0.95),
          new THREE.MeshStandardMaterial({ color: 0x9aa4b2, roughness: 0.8 }),
        );
        box.position.y = 0.75;
        box.castShadow = true;
        group.add(box);
      }
    }

    this.group.add(group);

    if (blocking) {
      this.boxes.push({
        x: slot.x,
        z: slot.z,
        halfW: halfW + 0.05,
        halfD: halfD + 0.05,
        height: 2,
        isFixture: true,
      });
    }
  }

  /* ------------------------------------------------------------------ */
  /*  Взаимодействие                                                    */
  /* ------------------------------------------------------------------ */

  setActive(active) {
    this.active = active;
    this.group.visible = active;
  }

  /** Точка появления при входе — сразу за дверью внутри зала. */
  spawnPoint() {
    return {
      x: this.building.x,
      z: this.building.z + this.innerHalfD - 1.6,
    };
  }

  /** Игрок стоит в дверном проёме или рядом с ним. */
  isNearDoor(x, z) {
    return Math.abs(x - this.building.x) < this.doorWidth / 2 + 1.2
      && z > this.building.z + this.innerHalfD - 3.4;
  }

  /**
   * Точка считается «внутри», если она в пределах зала или в дверном проёме.
   * Допуск по Z нужен, чтобы интерфейс магазина включался уже на пороге,
   * а не только в глубине зала.
   */
  contains(x, z) {
    const inWidth = Math.abs(x - this.building.x) < this.innerHalfW + 0.2;
    const inDoorway = Math.abs(x - this.building.x) < this.doorWidth / 2
      && z > this.building.z + this.innerHalfD - 0.5
      && z < this.building.z + this.building.halfD + 1.2;
    const inDepth = Math.abs(z - this.building.z) < this.innerHalfD;
    return inWidth && (inDepth || inDoorway);
  }

  update(time) {
    if (this.interiorLight) {
      this.interiorLight.intensity = 1.5 + 0.12 * Math.sin(time * 1.8);
    }
  }

  dispose() {
    this.world.group.remove(this.group);
    this.group.traverse((node) => {
      if (node.geometry) node.geometry.dispose();
      if (node.material) {
        const materials = Array.isArray(node.material) ? node.material : [node.material];
        materials.forEach((m) => {
          if (m.map) m.map.dispose();
          m.dispose();
        });
      }
    });
    this.boxes = [];
    this.fixtures = [];
  }
}
