/**
 * Юнит-тесты расстановки обстановки магазина.
 * Работают в Node без браузера: проверяют только геометрию.
 *
 * Запуск: node scripts/layout-test.mjs
 */
import { FIXTURE_SIZE, candidatesFor, footprintOf, isSpotFree, layoutFixtures, roomOf } from '../src/game/interior-layout.js';

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? ` — ${detail}` : ''}`);
}

// Габариты зданий из генератора города (CityService): 10..17 по ширине/глубине
const BUILDINGS = [
  { id: 1, x: -107, z: -97, halfW: 6.2, halfD: 5.8 },
  { id: 2, x: -85, z: -72, halfW: 8.5, halfD: 7.4 },
  { id: 3, x: -43, z: -95, halfW: 5.1, halfD: 5.0 },
  { id: 4, x: 12, z: 33, halfW: 7.9, halfD: 6.6 },
  { id: 5, x: -64, z: 64, halfW: 4.9, halfD: 4.9 },
];

const ALL_TYPES = ['SHELF', 'SHELF', 'SHELF', 'SHELF', 'FRIDGE', 'FRIDGE', 'COUNTER',
  'DECOR', 'DECOR', 'DECOR', 'LIGHT', 'LIGHT', 'LIGHT', 'WAREHOUSE_RACK', 'WAREHOUSE_RACK'];

function fixturesOf(types) {
  return types.map((type, i) => ({ id: i + 1, type, slotIndex: i }));
}

/** Пересечение двух прямоугольников с запасом. */
function overlaps(a, b) {
  return Math.abs(a.x - b.x) < (a.halfW + b.halfW) - 0.01
    && Math.abs(a.z - b.z) < (a.halfD + b.halfD) - 0.01;
}

/* ---------------- 1. Габариты с учётом поворота ---------------- */
{
  const size = { halfW: 1.25, halfD: 0.42 };
  const flat = footprintOf(size, 0);
  const turned = footprintOf(size, Math.PI / 2);
  check('Повёрнутый предмет меняет ширину и глубину',
    turned.halfW === size.halfD && turned.halfD === size.halfW,
    `0°: ${flat.halfW}×${flat.halfD}, 90°: ${turned.halfW}×${turned.halfD}`);
}

/* ---------------- 2. Полный набор в каждом здании ---------------- */
for (const building of BUILDINGS) {
  const room = roomOf(building);
  const { placed, skipped } = layoutFixtures(fixturesOf(ALL_TYPES), room);

  const outside = placed.filter((p) =>
    Math.abs(p.x - room.cx) + p.halfW > room.halfW + 0.02
    || Math.abs(p.z - room.cz) + p.halfD > room.halfD + 0.02);

  let overlapCount = 0;
  for (let i = 0; i < placed.length; i++) {
    for (let j = i + 1; j < placed.length; j++) {
      if (Boolean(placed[i].onCeiling) !== Boolean(placed[j].onCeiling)) continue;
      if (overlaps(placed[i], placed[j])) overlapCount++;
    }
  }

  const doorZ = room.cz + room.halfD;
  const doorBlocked = placed.filter((p) => !p.onCeiling
    && Math.abs(p.x - room.cx) < p.halfW + room.doorWidth / 2
    && Math.abs(p.z - doorZ) < p.halfD + 1.4).length;

  check(`Здание ${building.id}: мебель внутри стен`, outside.length === 0,
    `снаружи: ${outside.length} из ${placed.length}`);
  check(`Здание ${building.id}: мебель не пересекается`, overlapCount === 0,
    `пересечений: ${overlapCount} из ${placed.length}`);
  check(`Здание ${building.id}: проход к двери свободен`, doorBlocked === 0,
    `перекрывают: ${doorBlocked}`);
  check(`Здание ${building.id}: расставлено большинство предметов`,
    placed.length >= 11, `расставлено ${placed.length} из ${ALL_TYPES.length}, пропущено ${skipped.length}`);
}

/* ---------------- 3. Группировка по зонам ---------------- */
{
  const building = BUILDINGS[1];
  const room = roomOf(building);
  const { placed } = layoutFixtures(fixturesOf(ALL_TYPES), room);

  const byType = {};
  for (const p of placed) {
    (byType[p.fixture.type] = byType[p.fixture.type] ?? []).push(p);
  }

  const shelfLeft = (byType.SHELF ?? []).every((p) => p.x < room.cx);
  const fridgeRight = (byType.FRIDGE ?? []).every((p) => p.x > room.cx);
  const rackBack = (byType.WAREHOUSE_RACK ?? []).every((p) => p.z < room.cz);
  const counterFront = (byType.COUNTER ?? []).every((p) => p.z > room.cz);
  const lightCeiling = (byType.LIGHT ?? []).every((p) => p.onCeiling);

  check('Полки стоят у левой стены', shelfLeft, `полок: ${(byType.SHELF ?? []).length}`);
  check('Холодильники стоят у правой стены', fridgeRight, `холодильников: ${(byType.FRIDGE ?? []).length}`);
  check('Складские стеллажи у задней стены', rackBack, `стеллажей: ${(byType.WAREHOUSE_RACK ?? []).length}`);
  check('Касса ближе ко входу', counterFront, `касс: ${(byType.COUNTER ?? []).length}`);
  check('Свет закреплён на потолке', lightCeiling, `ламп: ${(byType.LIGHT ?? []).length}`);
}

/* ---------------- 4. Компактность группы ---------------- */
{
  const building = BUILDINGS[1];
  const room = roomOf(building);
  const { placed } = layoutFixtures(fixturesOf(ALL_TYPES), room);
  const shelves = placed.filter((p) => p.fixture.type === 'SHELF');

  let maxDistance = 0;
  for (let i = 0; i < shelves.length; i++) {
    for (let j = i + 1; j < shelves.length; j++) {
      const d = Math.hypot(shelves[i].x - shelves[j].x, shelves[i].z - shelves[j].z);
      maxDistance = Math.max(maxDistance, d);
    }
  }
  check('Одинаковые предметы стоят компактной группой', maxDistance < 14,
    `макс. расстояние между полками: ${maxDistance.toFixed(1)}`);
}

/* ---------------- 5. Пустой магазин и один предмет ---------------- */
{
  const room = roomOf(BUILDINGS[0]);
  const empty = layoutFixtures([], room);
  check('Пустой список даёт пустую расстановку', empty.placed.length === 0);

  const single = layoutFixtures(fixturesOf(['SHELF']), room);
  check('Один предмет расставляется', single.placed.length === 1);
}

/* ---------------- 6. Маленькое здание: места не хватает ---------------- */
{
  const tiny = { id: 99, x: 0, z: 0, halfW: 3.4, halfD: 3.4 };
  const room = roomOf(tiny);
  const { placed, skipped } = layoutFixtures(fixturesOf(ALL_TYPES), room);
  check('В маленьком здании предметы не вылезают за стены',
    placed.every((p) => Math.abs(p.x - room.cx) + p.halfW <= room.halfW + 0.02
      && Math.abs(p.z - room.cz) + p.halfD <= room.halfD + 0.02),
    `размещено ${placed.length}, пропущено ${skipped.length}`);
  check('Лишние предметы пропускаются, а не ломают расстановку',
    placed.length + skipped.length === ALL_TYPES.length);
}

/* ---------------- 7. Стабильность: порядок слотов ---------------- */
{
  const room = roomOf(BUILDINGS[1]);
  const a = layoutFixtures(fixturesOf(ALL_TYPES), room).placed;
  const b = layoutFixtures(fixturesOf(ALL_TYPES), room).placed;
  const same = JSON.stringify(a.map((p) => [p.x, p.z]))
    === JSON.stringify(b.map((p) => [p.x, p.z]));
  check('Расстановка детерминирована', same);
}

/* ---------------- 8. Все типы имеют габариты ---------------- */
{
  const missing = Object.keys(FIXTURE_SIZE).filter((t) => !FIXTURE_SIZE[t]);
  check('Для всех типов заданы габариты', missing.length === 0, missing.join(', '));
  const candidates = Object.keys(FIXTURE_SIZE)
    .map((t) => candidatesFor(t, roomOf(BUILDINGS[1]), FIXTURE_SIZE[t]).length);
  check('Каждый тип имеет варианты размещения',
    candidates.every((c) => c > 0), `кандидатов: ${candidates.join(', ')}`);
}

const failed = results.filter((r) => !r.ok);
console.log(`\nИтого: ${results.length - failed.length}/${results.length} проверок пройдено`);
if (failed.length) {
  console.log('Провалено:');
  failed.forEach((f) => console.log(`  - ${f.name} ${f.detail}`));
  process.exit(1);
}
