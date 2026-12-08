import * as THREE from 'three';

const WALK_SPEED = 7.2;
const RUN_SPEED = 12.5;
const ACCELERATION = 46;
const FRICTION = 12;
const GRAVITY = -26;
const JUMP_SPEED = 8.4;
const PLAYER_RADIUS = 0.85;
const EYE_HEIGHT = 1.65;

/**
 * Персонаж игрока и камера от третьего лица.
 *
 * Управление: WASD — движение относительно камеры, мышь — поворот камеры,
 * Shift — бег, Пробел — прыжок. Коллизии решает CityWorld.resolveCollision.
 */
export class PlayerController {
  constructor(scene, camera, world, domElement) {
    this.scene = scene;
    this.camera = camera;
    this.world = world;
    this.dom = domElement;

    this.position = new THREE.Vector3(0, 0, 0);
    this.velocity = new THREE.Vector3();
    this.yaw = 0;
    this.pitch = 0.24;
    this.cameraDistance = 9.5;
    this.cameraHeight = 3.1;
    this.onGround = true;
    this.enabled = false;
    this.pointerLocked = false;
    this.keys = new Set();
    this.dragging = false;
    this.walkPhase = 0;
    this.moving = false;
    this.lastSentPosition = new THREE.Vector3();
    this.positionDirty = false;

    this.group = new THREE.Group();
    this.buildCharacter();
    scene.add(this.group);

    this.cameraTarget = new THREE.Vector3();
    this.cameraPosition = new THREE.Vector3();

    this.bindEvents();
    this.updateCamera(0);
  }

  buildCharacter() {
    const bodyMaterial = new THREE.MeshStandardMaterial({ color: 0x3f7fd4, roughness: 0.65 });
    const skinMaterial = new THREE.MeshStandardMaterial({ color: 0xe0b090, roughness: 0.75 });
    const pantsMaterial = new THREE.MeshStandardMaterial({ color: 0x2b3548, roughness: 0.8 });
    const shoeMaterial = new THREE.MeshStandardMaterial({ color: 0x1c1f26, roughness: 0.7 });
    const hairMaterial = new THREE.MeshStandardMaterial({ color: 0x2a1f1a, roughness: 0.9 });

    this.body = new THREE.Mesh(new THREE.CapsuleGeometry(0.34, 0.62, 4, 10), bodyMaterial);
    this.body.position.y = 1.18;
    this.body.castShadow = true;
    this.group.add(this.body);

    this.head = new THREE.Mesh(new THREE.SphereGeometry(0.235, 14, 12), skinMaterial);
    this.head.position.y = 1.79;
    this.head.castShadow = true;
    this.group.add(this.head);

    const hair = new THREE.Mesh(new THREE.SphereGeometry(0.245, 14, 12, 0, Math.PI * 2, 0, Math.PI * 0.55), hairMaterial);
    hair.position.y = 1.81;
    this.group.add(hair);

    this.leftArm = new THREE.Mesh(new THREE.CapsuleGeometry(0.085, 0.5, 3, 8), bodyMaterial);
    this.leftArm.position.set(-0.44, 1.22, 0);
    this.leftArm.castShadow = true;
    this.group.add(this.leftArm);

    this.rightArm = new THREE.Mesh(new THREE.CapsuleGeometry(0.085, 0.5, 3, 8), bodyMaterial);
    this.rightArm.position.set(0.44, 1.22, 0);
    this.rightArm.castShadow = true;
    this.group.add(this.rightArm);

    this.leftLeg = new THREE.Mesh(new THREE.CapsuleGeometry(0.11, 0.55, 3, 8), pantsMaterial);
    this.leftLeg.position.set(-0.16, 0.5, 0);
    this.leftLeg.castShadow = true;
    this.group.add(this.leftLeg);

    this.rightLeg = new THREE.Mesh(new THREE.CapsuleGeometry(0.11, 0.55, 3, 8), pantsMaterial);
    this.rightLeg.position.set(0.16, 0.5, 0);
    this.rightLeg.castShadow = true;
    this.group.add(this.rightLeg);

    this.leftShoe = new THREE.Mesh(new THREE.BoxGeometry(0.19, 0.1, 0.3), shoeMaterial);
    this.leftShoe.position.set(-0.16, 0.06, 0.05);
    this.group.add(this.leftShoe);

    this.rightShoe = new THREE.Mesh(new THREE.BoxGeometry(0.19, 0.1, 0.3), shoeMaterial);
    this.rightShoe.position.set(0.16, 0.06, 0.05);
    this.group.add(this.rightShoe);

    // Мягкая тень под персонажем (дешёвая замена динамической)
    const shadowGeometry = new THREE.CircleGeometry(0.55, 16);
    const shadowMaterial = new THREE.MeshBasicMaterial({
      color: 0x000000,
      transparent: true,
      opacity: 0.28,
      depthWrite: false,
    });
    this.blobShadow = new THREE.Mesh(shadowGeometry, shadowMaterial);
    this.blobShadow.rotation.x = -Math.PI / 2;
    this.blobShadow.position.y = 0.02;
    this.group.add(this.blobShadow);
  }

  bindEvents() {
    this.onKeyDown = (event) => {
      if (!this.enabled) return;
      const code = event.code;
      if (['KeyW', 'KeyA', 'KeyS', 'KeyD', 'Space', 'ShiftLeft', 'ShiftRight'].includes(code)) {
        this.keys.add(code);
        if (code === 'Space') event.preventDefault();
      }
    };
    this.onKeyUp = (event) => {
      this.keys.delete(event.code);
    };
    this.onMouseMove = (event) => {
      if (!this.enabled) return;
      // Обзор мышью: либо захвачен курсор, либо зажата ЛКМ/ПКМ, либо зажат Ctrl.
      if (!this.pointerLocked && !this.dragging && !event.ctrlKey) return;
      const sensitivity = 0.0024;
      this.yaw -= event.movementX * sensitivity;
      this.pitch = Math.max(-0.42, Math.min(1.05, this.pitch + event.movementY * sensitivity));
    };
    this.onMouseDown = (event) => {
      if (!this.enabled) return;
      if (event.button === 0 || event.button === 2) this.dragging = true;
    };
    this.onMouseUp = () => {
      this.dragging = false;
    };
    this.onPointerLockChange = () => {
      this.pointerLocked = document.pointerLockElement === this.dom;
    };
    this.onWheel = (event) => {
      if (!this.enabled) return;
      this.cameraDistance = Math.max(4.5, Math.min(18, this.cameraDistance + event.deltaY * 0.012));
    };
    this.onContextMenu = (event) => event.preventDefault();

    window.addEventListener('keydown', this.onKeyDown);
    window.addEventListener('keyup', this.onKeyUp);
    window.addEventListener('mousemove', this.onMouseMove);
    window.addEventListener('mousedown', this.onMouseDown);
    window.addEventListener('mouseup', this.onMouseUp);
    window.addEventListener('wheel', this.onWheel, { passive: true });
    document.addEventListener('pointerlockchange', this.onPointerLockChange);
    this.dom.addEventListener('contextmenu', this.onContextMenu);
  }

  requestPointerLock() {
    if (!this.dom.requestPointerLock) return;
    try {
      const result = this.dom.requestPointerLock();
      // В новых браузерах метод возвращает Promise: отказ не должен ломать игру.
      if (result && typeof result.catch === 'function') {
        result.catch(() => {
          this.pointerLocked = false;
        });
      }
    } catch {
      this.pointerLocked = false;
    }
  }

  exitPointerLock() {
    if (document.pointerLockElement) {
      document.exitPointerLock();
    }
  }

  setPosition(x, y, z) {
    this.position.set(x, y, z);
    this.group.position.copy(this.position);
    this.lastSentPosition.copy(this.position);
    this.updateCamera(0);
  }

  setEnabled(enabled) {
    this.enabled = enabled;
    if (!enabled) {
      this.keys.clear();
      this.dragging = false;
      this.exitPointerLock();
    }
  }

  get isMoving() {
    return this.moving;
  }

  update(delta) {
    const dt = Math.min(delta, 0.05);

    if (this.enabled) {
      const forward = new THREE.Vector3(-Math.sin(this.yaw), 0, -Math.cos(this.yaw));
      const right = new THREE.Vector3(Math.cos(this.yaw), 0, -Math.sin(this.yaw));

      const direction = new THREE.Vector3();
      if (this.keys.has('KeyW')) direction.add(forward);
      if (this.keys.has('KeyS')) direction.sub(forward);
      if (this.keys.has('KeyD')) direction.add(right);
      if (this.keys.has('KeyA')) direction.sub(right);

      this.moving = direction.lengthSq() > 0.0001;
      if (this.moving) {
        direction.normalize();
        const sprinting = this.keys.has('ShiftLeft') || this.keys.has('ShiftRight');
        const speed = sprinting ? RUN_SPEED : WALK_SPEED;
        this.velocity.x += direction.x * ACCELERATION * dt;
        this.velocity.z += direction.z * ACCELERATION * dt;
        const horizontalSpeed = Math.hypot(this.velocity.x, this.velocity.z);
        if (horizontalSpeed > speed) {
          const scale = speed / horizontalSpeed;
          this.velocity.x *= scale;
          this.velocity.z *= scale;
        }
        // Плавный поворот персонажа в сторону движения
        const targetYaw = Math.atan2(direction.x, direction.z);
        let diff = targetYaw - this.group.rotation.y;
        while (diff > Math.PI) diff -= Math.PI * 2;
        while (diff < -Math.PI) diff += Math.PI * 2;
        this.group.rotation.y += diff * Math.min(1, dt * 14);
      } else {
        const damping = Math.max(0, 1 - FRICTION * dt);
        this.velocity.x *= damping;
        this.velocity.z *= damping;
        if (Math.abs(this.velocity.x) < 0.02) this.velocity.x = 0;
        if (Math.abs(this.velocity.z) < 0.02) this.velocity.z = 0;
      }

      if (this.keys.has('Space') && this.onGround) {
        this.velocity.y = JUMP_SPEED;
        this.onGround = false;
      }
    } else {
      this.velocity.x = 0;
      this.velocity.z = 0;
      this.moving = false;
    }

    this.velocity.y += GRAVITY * dt;
    this.position.x += this.velocity.x * dt;
    this.position.z += this.velocity.z * dt;
    this.position.y += this.velocity.y * dt;

    if (this.position.y <= 0) {
      this.position.y = 0;
      this.velocity.y = 0;
      this.onGround = true;
    }

    const resolved = this.world.resolveCollision(this.position.x, this.position.z, PLAYER_RADIUS);
    if (resolved.x !== this.position.x || resolved.z !== this.position.z) {
      // Гасим скорость о стену, чтобы не «прилипать»
      if (resolved.x !== this.position.x) this.velocity.x *= 0.2;
      if (resolved.z !== this.position.z) this.velocity.z *= 0.2;
      this.position.x = resolved.x;
      this.position.z = resolved.z;
    }

    this.group.position.copy(this.position);
    this.animate(dt);
    this.updateCamera(dt);

    if (this.position.distanceToSquared(this.lastSentPosition) > 0.25) {
      this.positionDirty = true;
    }
  }

  animate(dt) {
    const speed = Math.hypot(this.velocity.x, this.velocity.z);
    if (speed > 0.35) {
      this.walkPhase += dt * (4 + speed * 0.85);
    } else {
      this.walkPhase += dt * 1.1;
    }
    const swing = Math.min(1, speed / WALK_SPEED) * 0.85;
    const sin = Math.sin(this.walkPhase);

    this.leftLeg.rotation.x = sin * swing * 0.85;
    this.rightLeg.rotation.x = -sin * swing * 0.85;
    this.leftShoe.rotation.x = this.leftLeg.rotation.x * 0.4;
    this.rightShoe.rotation.x = this.rightLeg.rotation.x * 0.4;
    this.leftShoe.position.z = 0.05 + sin * swing * 0.22;
    this.rightShoe.position.z = 0.05 - sin * swing * 0.22;
    this.leftArm.rotation.x = -sin * swing * 0.75;
    this.rightArm.rotation.x = sin * swing * 0.75;

    // Лёгкое покачивание корпуса при ходьбе
    const bob = Math.abs(sin) * swing * 0.055;
    this.body.position.y = 1.18 + bob;
    this.head.position.y = 1.79 + bob;
    this.group.position.y = this.position.y;
  }

  updateCamera(delta) {
    const targetY = this.position.y + EYE_HEIGHT;
    this.cameraTarget.set(this.position.x, targetY, this.position.z);

    const cosPitch = Math.cos(this.pitch);
    const offsetX = Math.sin(this.yaw) * cosPitch * this.cameraDistance;
    const offsetZ = Math.cos(this.yaw) * cosPitch * this.cameraDistance;
    const offsetY = Math.sin(this.pitch) * this.cameraDistance + this.cameraHeight;

    const desired = new THREE.Vector3(
      this.position.x + offsetX,
      targetY + offsetY,
      this.position.z + offsetZ,
    );

    // Не даём камере уйти под землю
    desired.y = Math.max(desired.y, 1.2);

    if (delta > 0) {
      const lerp = Math.min(1, delta * 14);
      this.cameraPosition.lerp(desired, lerp);
    } else {
      this.cameraPosition.copy(desired);
    }

    this.camera.position.copy(this.cameraPosition);
    this.camera.lookAt(this.cameraTarget);
  }

  consumePositionUpdate() {
    if (!this.positionDirty) return null;
    this.positionDirty = false;
    this.lastSentPosition.copy(this.position);
    return {
      x: Number(this.position.x.toFixed(2)),
      y: Number(this.position.y.toFixed(2)),
      z: Number(this.position.z.toFixed(2)),
      cameraYaw: Number(this.yaw.toFixed(4)),
    };
  }

  dispose() {
    window.removeEventListener('keydown', this.onKeyDown);
    window.removeEventListener('keyup', this.onKeyUp);
    window.removeEventListener('mousemove', this.onMouseMove);
    window.removeEventListener('mousedown', this.onMouseDown);
    window.removeEventListener('mouseup', this.onMouseUp);
    window.removeEventListener('wheel', this.onWheel);
    document.removeEventListener('pointerlockchange', this.onPointerLockChange);
    this.dom.removeEventListener('contextmenu', this.onContextMenu);
    this.scene.remove(this.group);
  }
}
