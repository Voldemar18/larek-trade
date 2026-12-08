/**
 * Чистая геометрия расстановки обстановки магазина.
 *
 * Здесь нет Three.js и DOM: только математика. Это позволяет проверять
 * расстановку быстрыми юнит-тестами в Node, без запуска браузера и
 * программного рендеринга теней.
 *
 * Правила:
 *  1. Каждый тип предмета получает свою зону у стены — предметы стоят группами.
 *  2. Предмет никогда не выходит за внутренние стены помещения.
 *  3. Предметы не пересекаются между собой (с учётом поворота на 90°).
 *  4. Дверной проём и подход к нему остаются свободными.
 */

/** Габариты предметов без учёта поворота. */
export const FIXTURE_SIZE = {
  SHELF: { halfW: 1.25, halfD: 0.42 },
  FRIDGE: { halfW: 0.72, halfD: 0.5 },
  COUNTER: { halfW: 1.45, halfD: 0.58 },
  LIGHT: { halfW: 1.0, halfD: 0.35 },
  DECOR: { halfW: 0.5, halfD: 0.5 },
  WAREHOUSE_RACK: { halfW: 1.2, halfD: 0.5 },
};

const GAP = 0.35;
const MARGIN = 0.12;

/** Габариты с учётом поворота: при 90° ширина и глубина меняются местами. */
export function footprintOf(size, rotation = 0) {
  const quarterTurn = Math.abs(Math.abs(rotation) - Math.PI / 2) < 0.01;
  return quarterTurn
    ? { halfW: size.halfD, halfD: size.halfW }
    : { halfW: size.halfW, halfD: size.halfD };
}

/**
 * Геометрия комнаты, построенная по внешним габаритам здания.
 */
export function roomOf(building) {
  const wallThickness = 0.35;
  return {
    cx: building.x,
    cz: building.z,
    halfW: Math.max(3.0, building.halfW - wallThickness),
    halfD: Math.max(3.0, building.halfD - wallThickness),
    doorWidth: 2.6,
  };
}

function pushRow(list, axis, fixed, from, to, step, rotation) {
  const safeStep = Math.abs(step) < 0.01 ? 1 : Math.abs(step);
  const start = Math.min(from, to);
  const end = Math.max(from, to);
  for (let v = start; v <= end + 1e-6; v += safeStep) {
    list.push(axis === 'x'
      ? { x: v, z: fixed, rotation }
      : { x: fixed, z: v, rotation });
  }
}

/**
 * Возможные места для предмета данного типа, в порядке приоритета.
 */
export function candidatesFor(type, room, size) {
  const { cx, cz, halfW: iw, halfD: id } = room;
  const list = [];

  switch (type) {
    case 'SHELF': {
      // Левая стена, отступ от заднего угла (там стоят складские стеллажи)
      const start = cz - id + size.halfW + 2.2;
      const end = cz + id - size.halfW - 2.6;
      const x1 = cx - iw + size.halfD + 0.15;
      pushRow(list, 'z', x1, start, end, size.halfW * 2 + GAP, Math.PI / 2);
      // Второй ряд глубже в зал
      const x2 = x1 + size.halfD * 2 + GAP;
      pushRow(list, 'z', x2, start, end, size.halfW * 2 + GAP, Math.PI / 2);
      break;
    }
    case 'FRIDGE': {
      const start = cz - id + size.halfW + 2.2;
      const end = cz + id - size.halfW - 3.0;
      const x = cx + iw - size.halfD - 0.15;
      pushRow(list, 'z', x, start, end, size.halfW * 2 + GAP, -Math.PI / 2);
      break;
    }
    case 'WAREHOUSE_RACK': {
      const start = cx - iw + size.halfW + 2.4;
      const end = cx + iw - size.halfW - 2.4;
      const z = cz - id + size.halfD + 0.15;
      pushRow(list, 'x', z, start, end, size.halfW * 2 + GAP, 0);
      break;
    }
    case 'COUNTER': {
      const start = cz + id - size.halfD - 2.2;
      const end = cz - id + size.halfD + 3.0;
      const x = cx + iw - size.halfW - 0.4;
      pushRow(list, 'z', x, start, end, size.halfD * 2 + 1.0, 0);
      break;
    }
    case 'DECOR': {
      list.push(
        { x: cx - iw + size.halfW + 0.2, z: cz + id - size.halfD - 0.2, rotation: 0 },
        { x: cx + iw - size.halfW - 0.2, z: cz - id + size.halfD + 0.2, rotation: 0 },
        { x: cx - iw + size.halfW + 0.2, z: cz + id - size.halfD - 2.4, rotation: 0 },
        { x: cx + iw - size.halfW - 0.2, z: cz + id - size.halfD - 0.2, rotation: 0 },
        { x: cx - size.halfW - 2.8, z: cz + id - size.halfD - 0.2, rotation: 0 },
        { x: cx + size.halfW + 2.8, z: cz + id - size.halfD - 0.2, rotation: 0 },
      );
      break;
    }
    case 'LIGHT': {
      // Потолок: места на полу не занимает
      for (let row = 0; row < 3; row++) {
        for (let col = 0; col < 3; col++) {
          list.push({
            x: cx - iw * 0.6 + col * (iw * 1.2 / 2),
            z: cz - id * 0.5 + row * (id * 0.55),
            rotation: 0,
            onCeiling: true,
          });
        }
      }
      break;
    }
    default: {
      pushRow(list, 'x', cz - id + size.halfD + 0.2,
        cx - iw + size.halfW + 0.2, cx + iw - size.halfW - 0.2, size.halfW * 2 + GAP, 0);
    }
  }
  return list;
}

/** Свободно ли место: внутри стен, не у двери и не поверх другого предмета. */
export function isSpotFree(spot, halfW, halfD, placed, room) {
  const { cx, cz, halfW: iw, halfD: id, doorWidth } = room;

  if (!spot.onCeiling) {
    if (Math.abs(spot.x - cx) + halfW > iw - MARGIN) return false;
    if (Math.abs(spot.z - cz) + halfD > id - MARGIN) return false;

    const doorZ = cz + id;
    const nearDoorZ = Math.abs(spot.z - doorZ) < halfD + 1.5;
    const nearDoorX = Math.abs(spot.x - cx) < halfW + doorWidth / 2 + 0.6;
    if (nearDoorZ && nearDoorX) return false;
  }

  for (const other of placed) {
    if (Boolean(spot.onCeiling) !== Boolean(other.onCeiling)) continue;
    const overlapX = Math.abs(spot.x - other.x) < halfW + other.halfW + MARGIN;
    const overlapZ = Math.abs(spot.z - other.z) < halfD + other.halfD + MARGIN;
    if (overlapX && overlapZ) return false;
  }
  return true;
}

/**
 * Раскладывает список предметов по свободным местам.
 * Возвращает массив { fixture, x, z, rotation, halfW, halfD, onCeiling }.
 * Предметы, для которых места не нашлось, попадают в `skipped`.
 */
export function layoutFixtures(fixtures, room) {
  const placed = [];
  const result = [];
  const skipped = [];
  const sorted = [...fixtures].sort((a, b) => a.slotIndex - b.slotIndex);

  for (const fixture of sorted) {
    const size = FIXTURE_SIZE[fixture.type] ?? { halfW: 0.8, halfD: 0.5 };
    const candidates = candidatesFor(fixture.type, room, size);
    let chosen = null;
    let footprint = null;

    for (const candidate of candidates) {
      const fp = footprintOf(size, candidate.rotation);
      if (isSpotFree(candidate, fp.halfW, fp.halfD, placed, room)) {
        chosen = candidate;
        footprint = fp;
        break;
      }
    }

    if (!chosen) {
      skipped.push(fixture);
      continue;
    }

    placed.push({
      x: chosen.x,
      z: chosen.z,
      halfW: footprint.halfW,
      halfD: footprint.halfD,
      onCeiling: Boolean(chosen.onCeiling),
    });
    result.push({
      fixture,
      x: chosen.x,
      z: chosen.z,
      rotation: chosen.rotation ?? 0,
      halfW: footprint.halfW,
      halfD: footprint.halfD,
      onCeiling: Boolean(chosen.onCeiling),
    });
  }
  return { placed: result, skipped };
}
