/**
 * Автотест интерфейса через Chrome DevTools Protocol.
 * Проверяет загрузку 3D-сцены, создание игрока, работу панелей,
 * экономические действия и сохранение прогресса.
 *
 * Запуск: node scripts/ui-test.mjs [url]
 */
import { spawn } from 'node:child_process';
import { existsSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const URL_TARGET = process.argv[2] ?? 'http://localhost:8080/';
const CHROME_CANDIDATES = [
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
  'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
];
const PORT = 9333;

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok, detail });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? ` — ${detail}` : ''}`);
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function waitFor(fn, timeoutMs = 20000, intervalMs = 250) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const value = await fn();
      if (value) return value;
    } catch {
      /* повторяем */
    }
    await sleep(intervalMs);
  }
  return null;
}

class Cdp {
  constructor(ws) {
    this.ws = ws;
    this.id = 0;
    this.pending = new Map();
    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
      if (message.id && this.pending.has(message.id)) {
        const { resolve, reject } = this.pending.get(message.id);
        this.pending.delete(message.id);
        if (message.error) reject(new Error(message.error.message));
        else resolve(message.result);
      }
    });
  }

  send(method, params = {}) {
    const id = ++this.id;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify({ id, method, params }));
      setTimeout(() => {
        if (this.pending.has(id)) {
          this.pending.delete(id);
          reject(new Error(`CDP timeout: ${method}`));
        }
      }, 180000);
    });
  }

  async evaluate(expression) {
    const result = await this.send('Runtime.evaluate', {
      expression,
      awaitPromise: true,
      returnByValue: true,
      userGesture: true,
    });
    if (result.exceptionDetails) {
      throw new Error(result.exceptionDetails.exception?.description ?? 'evaluate failed');
    }
    return result.result.value;
  }
}

async function main() {
  const chromePath = CHROME_CANDIDATES.find((path) => existsSync(path));
  if (!chromePath) {
    console.error('Chrome/Edge не найден');
    process.exit(2);
  }

  const profileDir = mkdtempSync(join(tmpdir(), 'larek-chrome-'));
  const chrome = spawn(
    chromePath,
    [
      '--headless=new',
      `--remote-debugging-port=${PORT}`,
      `--user-data-dir=${profileDir}`,
      '--no-first-run',
      '--no-default-browser-check',
      '--enable-unsafe-swiftshader',
      '--use-gl=angle',
      '--use-angle=swiftshader',
      '--window-size=1440,900',
      'about:blank',
    ],
    { stdio: 'ignore' },
  );

  const consoleErrors = [];

  try {
    const version = await waitFor(async () => {
      try {
        const response = await fetch(`http://127.0.0.1:${PORT}/json/version`);
        return response.ok ? response.json() : null;
      } catch {
        return null;
      }
    }, 25000);
    if (!version) throw new Error('Chrome не запустился');

    const targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
    const page = targets.find((entry) => entry.type === 'page');
    if (!page) throw new Error('Страница не найдена');

    const ws = new WebSocket(page.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => {
      ws.addEventListener('open', resolve, { once: true });
      ws.addEventListener('error', reject, { once: true });
    });
    const cdp = new Cdp(ws);

    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
      if (message.method === 'Runtime.exceptionThrown') {
        const details = message.params.exceptionDetails;
        consoleErrors.push(
          details.exception?.description ?? details.text ?? 'unknown exception',
        );
      }
      if (message.method === 'Runtime.consoleAPICalled' && message.params.type === 'error') {
        consoleErrors.push(
          message.params.args.map((arg) => arg.value ?? arg.description ?? '').join(' '),
        );
      }
    });

    await cdp.send('Runtime.enable');
    await cdp.send('Page.enable');
    await cdp.send('Log.enable');

    await cdp.send('Page.navigate', { url: URL_TARGET });

    // 1. Загрузка приложения и построение города
    const loaded = await waitFor(
      () =>
        cdp.evaluate(`(() => {
          const s = window.__LAREK && window.__LAREK.state;
          if (!s || !s.game || !s.game.world) return false;
          return s.game.world.buildingBoxes.length > 0 && s.game.player !== undefined;
        })()`),
      45000,
    );
    check('Приложение загрузилось, город построен', Boolean(loaded));

    const cityInfo = await cdp.evaluate(`(() => {
      const g = window.__LAREK.state.game;
      return {
        buildings: g.world.buildingBoxes.length,
        npc: g.npc.npcs.length,
        slots: g.world.slotMarkers.length,
        interactables: g.world.interactables.length,
        districts: g.layoutData.districts.length,
      };
    })()`);
    check('Город содержит здания', cityInfo.buildings > 40, `зданий: ${cityInfo.buildings}`);
    check('Районы загружены в мир', cityInfo.districts === 4, `районов: ${cityInfo.districts}`);
    check('Интерактивные объекты размечены', cityInfo.interactables > 20, `объектов: ${cityInfo.interactables}`);
    check('NPC созданы', cityInfo.npc > 30, `NPC: ${cityInfo.npc}`);

    const formVisible = await waitFor(
      () => cdp.evaluate(`!document.getElementById('start-form').classList.contains('hidden')`),
      20000,
    );
    check('Форма старта доступна', Boolean(formVisible));

    // 2. Создание игрока
    await cdp.evaluate(`(() => {
      document.getElementById('player-name').value = 'UITest' + Math.floor(Math.random() * 100000);
      document.getElementById('start-form').dispatchEvent(new Event('submit', { cancelable: true, bubbles: true }));
      return true;
    })()`);

    const hudVisible = await waitFor(
      () => cdp.evaluate(`!document.getElementById('hud').classList.contains('hidden')`),
      40000,
    );
    check('HUD отображается', Boolean(hudVisible));

    // 2.1. Обучалка показывается при первом запуске
    const tutorialVisible = await waitFor(
      () => cdp.evaluate(`!document.getElementById('tutorial').classList.contains('hidden')`),
      10000,
    );
    check('Обучалка запускается автоматически', Boolean(tutorialVisible));

    if (tutorialVisible) {
      const tutorialData = await cdp.evaluate(`(() => ({
        title: document.getElementById('tutorial-title').textContent,
        step: document.getElementById('tutorial-step').textContent,
        keys: document.getElementById('tutorial-keys').children.length,
        textLength: document.getElementById('tutorial-text').innerHTML.length,
      }))()`);
      check('Первый шаг обучалки заполнен', tutorialData.textLength > 50 && tutorialData.title.length > 3,
        JSON.stringify(tutorialData));

      // Пролистаем все шаги вперёд
      const steps = await cdp.evaluate(`(async () => {
        const titles = [];
        for (let i = 0; i < 12; i++) {
          titles.push(document.getElementById('tutorial-title').textContent);
          const next = document.getElementById('tutorial-next');
          if (next.textContent.includes('Начать')) { next.click(); break; }
          next.click();
          await new Promise((r) => setTimeout(r, 60));
        }
        return titles;
      })()`);
      check('Все шаги обучалки проходятся', steps.length >= 6, `шагов: ${steps.length}`);
      check('Обучалка закрывается по завершении',
        await cdp.evaluate(`document.getElementById('tutorial').classList.contains('hidden')`));
    }

    const gameInfo = await cdp.evaluate(`(() => {
      const ui = window.__LAREK.ui;
      return {
        balance: ui.state.player.balance,
        stores: ui.state.stores.length,
        districts: ui.state.districts.length,
        products: ui.products.length,
        suppliers: ui.suppliers.length,
        categories: ui.categories.length,
        position: [window.__LAREK.state.game.player.position.x, window.__LAREK.state.game.player.position.z],
      };
    })()`);
    check('Стартовый магазин выдан', gameInfo.stores >= 1, `магазинов: ${gameInfo.stores}`);
    check('Каталог загружен', gameInfo.products > 20, `товаров: ${gameInfo.products}`);
    check('Категории загружены', gameInfo.categories >= 5, `категорий: ${gameInfo.categories}`);
    check('Поставщики загружены', gameInfo.suppliers >= 4, `поставщиков: ${gameInfo.suppliers}`);
    check('Стартовый капитал начислен', Number(gameInfo.balance) > 0, `баланс: ${gameInfo.balance}`);

    const spawnFree = await cdp.evaluate(`(() => {
      const g = window.__LAREK.state.game;
      return !g.world.isInsideBuilding(g.player.position.x, g.player.position.z, 0.5);
    })()`);
    check('Игрок появляется вне зданий', Boolean(spawnFree), JSON.stringify(gameInfo.position));

    // 3. Движение персонажа
    const before = await cdp.evaluate(`[window.__LAREK.state.game.player.position.x, window.__LAREK.state.game.player.position.z]`);
    await cdp.evaluate(`(() => {
      const g = window.__LAREK.state.game;
      g.player.enabled = true;
      g.player.keys.add('KeyW');
      return true;
    })()`);
    await sleep(1100);
    await cdp.evaluate(`window.__LAREK.state.game.player.keys.delete('KeyW')`);
    const after = await cdp.evaluate(`[window.__LAREK.state.game.player.position.x, window.__LAREK.state.game.player.position.z]`);
    const moved = Math.hypot(after[0] - before[0], after[1] - before[1]);
    check('Персонаж двигается по WASD', moved > 0.5, `смещение: ${moved.toFixed(2)}`);

    // 4. Коллизии
    const collision = await cdp.evaluate(`(() => {
      const g = window.__LAREK.state.game;
      const box = g.world.buildingBoxes.filter(b => b.height > 3)[3];
      const resolved = g.world.resolveCollision(box.x, box.z, 0.85);
      return {
        stillInside: g.world.isInsideBuilding(resolved.x, resolved.z, 0.5),
        resolved,
      };
    })()`);
    check('Коллизия выталкивает из здания', !collision.stillInside, JSON.stringify(collision.resolved));

    // 5. Панели интерфейса
    for (const panel of ['stores', 'catalog', 'suppliers', 'finance', 'progress', 'notifications']) {
      const ok = await cdp.evaluate(`(async () => {
        await window.__LAREK.ui.openPanel('${panel}', {});
        const body = document.getElementById('modal-body');
        return !document.getElementById('modal-root').classList.contains('hidden') && body.innerHTML.length > 100;
      })()`);
      check(`Панель «${panel}» открывается`, Boolean(ok));
    }

    // 6. Вкладки магазина
    for (const tab of ['overview', 'warehouse', 'assortment', 'supplies', 'automation', 'upgrades', 'sales']) {
      const ok = await cdp.evaluate(`(async () => {
        const ui = window.__LAREK.ui;
        await ui.openPanel('store', { storeId: ui.state.stores[0].id, tab: '${tab}' });
        return document.getElementById('modal-body').innerHTML.length > 80;
      })()`);
      check(`Вкладка магазина «${tab}»`, Boolean(ok));
    }

    await cdp.evaluate(`window.__LAREK.ui.closePanel()`);

    // 6.1. Обстановка магазина: каталог и покупка
    const fixtures = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const storeId = ui.state.stores[0].id;
      const catalog = await window.__LAREK.api.fixtureCatalog(ui.state.player.id, storeId);
      const before = ui.state.stores[0].warehouseCapacity;
      const shelf = catalog.find(c => c.type === 'SHELF');
      await window.__LAREK.api.buyFixture(ui.state.player.id, storeId, 'SHELF');
      await ui.refreshState();
      const installed = await window.__LAREK.api.fixtures(ui.state.player.id, storeId);
      const after = ui.state.stores[0].warehouseCapacity;
      return {
        catalogSize: catalog.length,
        shelfPrice: shelf.price,
        installed: installed.length,
        before, after,
        fixturesCount: ui.state.stores[0].fixturesCount,
      };
    })()`);
    check('Каталог обстановки доступен', fixtures.catalogSize >= 6, `позиций: ${fixtures.catalogSize}`);
    check('Предмет обстановки покупается', fixtures.installed === 1, `установлено: ${fixtures.installed}`);
    check('Счётчик обстановки в магазине обновился', fixtures.fixturesCount === 1,
      `fixturesCount: ${fixtures.fixturesCount}`);

    const rackResult = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const storeId = ui.state.stores[0].id;
      const before = ui.state.stores[0].warehouseCapacity;
      await window.__LAREK.api.buyFixture(ui.state.player.id, storeId, 'WAREHOUSE_RACK');
      await ui.refreshState();
      return { before, after: ui.state.stores[0].warehouseCapacity };
    })()`);
    check('Складской стеллаж увеличивает вместимость',
      rackResult.after > rackResult.before, `${rackResult.before} → ${rackResult.after}`);

    const assortmentBonus = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const store = ui.state.stores[0];
      return store.assortmentLimit;
    })()`);
    check('Обстановка расширяет лимит ассортимента', assortmentBonus > 6, `лимит: ${assortmentBonus}`);

    // 6.2. Интерьер встроен в здание: вход через дверь, город остаётся видимым
    const interior = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const game = window.__LAREK.state.game;
      const store = ui.state.stores[0];
      const building = game.world.buildingBoxes.find(b => b.id === store.buildingId);
      const interior = game.world.interiors.get(store.buildingId);
      return {
        exists: Boolean(interior),
        registered: game.world.interiorBuildingIds.has(store.buildingId),
        walls: interior ? interior.boxes.filter(b => !b.isFixture).length : 0,
        doorWidth: interior ? interior.doorWidth : 0,
        buildingX: building.x,
        buildingZ: building.z,
        doorZ: building.z + building.halfD,
        cityVisible: game.world.group.visible,
      };
    })()`);
    check('Интерьер построен внутри здания', interior.exists === true);
    check('Здание стало проходимым через дверь', interior.registered === true);
    check('Внутри есть стены помещения', interior.walls >= 5, `стен: ${interior.walls}`);
    check('Дверной проём задан', interior.doorWidth > 1.5, `ширина: ${interior.doorWidth}`);

    // Пешком через дверь
    const walkedIn = await cdp.evaluate(`(async () => {
      const game = window.__LAREK.state.game;
      const store = window.__LAREK.ui.state.stores[0];
      const building = game.world.buildingBoxes.find(b => b.id === store.buildingId);
      // Ставим игрока перед дверью и идём внутрь (yaw=0 → движение в −Z)
      game.player.setPosition(building.x, 0, building.z + building.halfD + 1.5);
      game.player.yaw = 0;
      await new Promise(r => setTimeout(r, 120));
      game.player.enabled = true;
      game.player.keys.add('KeyW');
      await new Promise(r => setTimeout(r, 2400));
      game.player.keys.delete('KeyW');
      await new Promise(r => setTimeout(r, 200));
      const p = game.player.position;
      return {
        inside: game.isInsideInterior(),
        cityVisible: game.world.group.visible === true,
        z: p.z,
        buildingZ: building.z,
        halfD: building.halfD,
        hudVisible: !document.getElementById('interior-hud').classList.contains('hidden'),
      };
    })()`);
    check('Игрок проходит в дверь пешком', walkedIn.inside === true,
      `позиция z=${walkedIn.z.toFixed(1)}, центр здания z=${walkedIn.buildingZ}`);
    check('Город остаётся видимым внутри', walkedIn.cityVisible === true);
    check('HUD интерьера появляется сам', walkedIn.hudVisible === true);

    // Мебель не выходит за стены
    const furnitureInside = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      await ui.loadAllFixtures();
      await new Promise(r => setTimeout(r, 200));
      const game = window.__LAREK.state.game;
      const store = ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);
      const b = interior.building;
      const fixtureBoxes = interior.boxes.filter(box => box.isFixture);
      const outside = fixtureBoxes.filter(box =>
        Math.abs(box.x - b.x) + box.halfW > b.halfW - 0.2 ||
        Math.abs(box.z - b.z) + box.halfD > b.halfD - 0.2
      );
      return {
        fixtures: fixtureBoxes.length,
        outside: outside.map(o => ({ x: Math.round(o.x), z: Math.round(o.z) })),
        meshes: interior.fixtures.length,
      };
    })()`);
    check('Мебель не выходит за стены здания', furnitureInside.outside.length === 0,
      `снаружи: ${JSON.stringify(furnitureInside.outside)}`);
    check('Обстановка расставлена внутри', furnitureInside.fixtures >= 2,
      `предметов: ${furnitureInside.fixtures}, мешей: ${furnitureInside.meshes}`);

    // Группировка: одинаковые предметы рядом друг с другом
    const grouped = await cdp.evaluate(`(() => {
      const game = window.__LAREK.state.game;
      const store = window.__LAREK.ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);
      const byType = new Map();
      for (const f of interior.fixtures) {
        const list = byType.get(f.type) ?? [];
        list.push(f);
        byType.set(f.type, list);
      }
      const positions = new Map();
      for (const child of interior.group.children) {
        if (child.userData.isFixture) {
          positions.set(child.userData.fixture.id, { x: child.position.x, z: child.position.z });
        }
      }
      let maxDistance = 0;
      for (const [type, list] of byType) {
        const pts = list.map(f => positions.get(f.id)).filter(Boolean);
        for (let i = 0; i < pts.length; i++) {
          for (let j = i + 1; j < pts.length; j++) {
            const d = Math.hypot(pts[i].x - pts[j].x, pts[i].z - pts[j].z);
            maxDistance = Math.max(maxDistance, d);
          }
        }
      }
      return { types: byType.size, maxDistance };
    })()`);
    check('Одинаковые предметы стоят группой', grouped.maxDistance < 12,
      `макс. разброс внутри типа: ${grouped.maxDistance.toFixed(1)}`);

    // Мебель не пересекается друг с другом и не перекрывает дверной проём
    const layout = await cdp.evaluate(`(() => {
      const game = window.__LAREK.state.game;
      const store = window.__LAREK.ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);
      const boxes = interior.boxes.filter(b => b.isFixture);
      const overlaps = [];
      for (let i = 0; i < boxes.length; i++) {
        for (let j = i + 1; j < boxes.length; j++) {
          const a = boxes[i], b = boxes[j];
          const overlapX = Math.abs(a.x - b.x) < (a.halfW + b.halfW);
          const overlapZ = Math.abs(a.z - b.z) < (a.halfD + b.halfD);
          if (overlapX && overlapZ) overlaps.push([i, j]);
        }
      }
      const b = interior.building;
      const doorX = b.x;
      const doorZ = b.z + interior.innerHalfD;
      const blockingDoor = boxes.filter(box =>
        Math.abs(box.x - doorX) < box.halfW + interior.doorWidth / 2 &&
        Math.abs(box.z - doorZ) < box.halfD + 1.6
      ).length;
      return { count: boxes.length, overlaps: overlaps.length, blockingDoor };
    })()`);
    check('Предметы не пересекаются между собой', layout.overlaps === 0,
      `пересечений: ${layout.overlaps} из ${layout.count} предметов`);
    check('Дверной проём свободен', layout.blockingDoor === 0,
      `перекрывают дверь: ${layout.blockingDoor}`);

    // 6.4. Полный набор мебели: проверка плотной расстановки
    const fullSet = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const game = window.__LAREK.state.game;
      const store = ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);

      // Расстановка проверяется напрямую, без покупок: деньги и лимиты
      // к геометрии отношения не имеют.
      const types = ['SHELF','SHELF','SHELF','SHELF','FRIDGE','FRIDGE','COUNTER',
                     'DECOR','DECOR','DECOR','LIGHT','LIGHT','LIGHT','WAREHOUSE_RACK','WAREHOUSE_RACK'];
      const fake = types.map((type, i) => ({
        id: 10000 + i, type, slotIndex: i, cost: 1000, resaleValue: 500, gameDay: 1,
      }));
      interior.setFixtures(fake);

      const boxes = interior.boxes.filter(b => b.isFixture);
      const iw = interior.innerHalfW;
      const id = interior.innerHalfD;
      const b = interior.building;

      const outside = boxes.filter(box =>
        Math.abs(box.x - b.x) + box.halfW > iw + 0.02 ||
        Math.abs(box.z - b.z) + box.halfD > id + 0.02
      ).length;

      let overlaps = 0;
      for (let i = 0; i < boxes.length; i++) {
        for (let j = i + 1; j < boxes.length; j++) {
          const a = boxes[i], c = boxes[j];
          if (Math.abs(a.x - c.x) < (a.halfW + c.halfW) - 0.01 &&
              Math.abs(a.z - c.z) < (a.halfD + c.halfD) - 0.01) overlaps++;
        }
      }

      const doorBlocked = boxes.filter(box =>
        Math.abs(box.x - b.x) < box.halfW + interior.doorWidth / 2 &&
        Math.abs(box.z - (b.z + id)) < box.halfD + 1.4
      ).length;

      const meshes = interior.group.children.filter(c => c.userData.isFixture);
      const byType = {};
      for (const m of meshes) {
        const t = m.userData.fixture.type;
        (byType[t] = byType[t] ?? []).push({ x: m.position.x, z: m.position.z });
      }
      const shelfLeft = (byType.SHELF ?? []).every(p => p.x < b.x);
      const fridgeRight = (byType.FRIDGE ?? []).every(p => p.x > b.x);
      const rackBack = (byType.WAREHOUSE_RACK ?? []).every(p => p.z < b.z);

      return {
        fixtureCount: boxes.length,
        meshes: meshes.length,
        outside,
        overlaps,
        doorBlocked,
        shelfLeft,
        fridgeRight,
        rackBack,
        counts: Object.fromEntries(Object.entries(byType).map(([k, v]) => [k, v.length])),
      };
    })()`);
    check('Полный набор мебели расставлен', fullSet.meshes >= 10,
      `мешей: ${fullSet.meshes}, коллизий: ${fullSet.fixtureCount}, по типам: ${JSON.stringify(fullSet.counts)}`);
    check('Вся мебель внутри стен', fullSet.outside === 0,
      `снаружи: ${fullSet.outside} из ${fullSet.fixtureCount}`);
    check('Мебель не пересекается при плотной расстановке', fullSet.overlaps === 0,
      `пересечений: ${fullSet.overlaps} из ${fullSet.fixtureCount}`);
    check('Проход к двери свободен при полной мебели', fullSet.doorBlocked === 0,
      `перекрывают: ${fullSet.doorBlocked}`);
    check('Полки стоят у левой стены', fullSet.shelfLeft === true);
    check('Холодильники стоят у правой стены', fullSet.fridgeRight === true);
    check('Складские стеллажи у задней стены', fullSet.rackBack === true);

    // Возвращаем реальную обстановку из базы
    await cdp.evaluate(`window.__LAREK.ui.loadAllFixtures()`);

    // Ctrl + мышь вращает камеру
    const ctrlLook = await cdp.evaluate(`(() => {
      const game = window.__LAREK.state.game;
      game.player.enabled = true;
      game.player.pointerLocked = false;
      game.player.dragging = false;
      const before = game.player.yaw;
      window.dispatchEvent(new MouseEvent('mousemove', { movementX: 120, movementY: 0, ctrlKey: true, bubbles: true }));
      const afterCtrl = game.player.yaw;
      // Без Ctrl камера не должна вращаться
      window.dispatchEvent(new MouseEvent('mousemove', { movementX: 120, movementY: 0, ctrlKey: false, bubbles: true }));
      const afterPlain = game.player.yaw;
      return { before, afterCtrl, afterPlain };
    })()`);
    check('Ctrl + мышь вращает камеру',
      Math.abs(ctrlLook.afterCtrl - ctrlLook.before) > 0.05,
      `${ctrlLook.before.toFixed(3)} → ${ctrlLook.afterCtrl.toFixed(3)}`);
    check('Без Ctrl камера не вращается',
      Math.abs(ctrlLook.afterPlain - ctrlLook.afterCtrl) < 0.001);

    // Движение внутри помещения: персонаж двигается и не выходит за стены
    const movedInside = await cdp.evaluate(`(async () => {
      const game = window.__LAREK.state.game;
      const store = window.__LAREK.ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);
      const before = [game.player.position.x, game.player.position.z];
      game.player.enabled = true;
      // Идём к центру зала — там гарантированно свободно
      game.player.yaw = Math.PI / 2;
      game.player.keys.add('KeyW');
      await new Promise(r => setTimeout(r, 900));
      game.player.keys.delete('KeyW');
      const after = [game.player.position.x, game.player.position.z];
      const inside = interior.contains(after[0], after[1]);
      const insideWalls = Math.abs(after[0] - interior.building.x) <= interior.innerHalfW + 0.3
        && Math.abs(after[1] - interior.building.z) <= interior.innerHalfD + 1.4;
      return {
        dist: Math.hypot(after[0]-before[0], after[1]-before[1]),
        inside,
        insideWalls,
        stateInside: game.isInsideInterior(),
      };
    })()`);
    check('Персонаж двигается внутри помещения', movedInside.dist > 0.2,
      `смещение: ${movedInside.dist.toFixed(2)}`);
    check('Персонаж не выходит за стены помещения', movedInside.insideWalls === true);
    check('Игрок остаётся внутри помещения', movedInside.stateInside === true);

    // 6.3. Выход из интерьера
    const exited = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const game = window.__LAREK.state.game;
      await ui.exitInterior();
      await new Promise((r) => setTimeout(r, 500));
      const building = game.world.buildingBoxes.find(b => b.id === ui.state.stores[0].buildingId);
      return {
        inside: game.isInsideInterior(),
        cityVisible: game.world.group.visible === true,
        hudHidden: document.getElementById('interior-hud').classList.contains('hidden'),
        outside: Math.abs(game.player.position.z - building.z) > building.halfD - 1,
      };
    })()`);
    check('Выход из магазина работает', exited.inside === false);
    check('Игрок оказывается снаружи', exited.outside === true);
    check('Город снова виден', exited.cityVisible === true);
    check('HUD интерьера скрыт', exited.hudHidden === true);

    // 6.4. Телепорт к магазину
    const teleport = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const game = window.__LAREK.state.game;
      const store = ui.state.stores[0];
      // Сначала уводим игрока в противоположный конец города
      game.player.setPosition(0, 0, 0);
      await new Promise((r) => setTimeout(r, 200));
      const before = [game.player.position.x, game.player.position.z];
      ui.teleportToStore(store.id);
      await new Promise((r) => setTimeout(r, 400));
      const after = [game.player.position.x, game.player.position.z];
      const building = game.world.buildingBoxes.find(b => b.id === store.buildingId);
      const distanceToCenter = building ? Math.hypot(after[0]-building.x, after[1]-building.z) : 999;
      return {
        before, after,
        distance: Math.hypot(after[0]-before[0], after[1]-before[1]),
        distanceToCenter,
        maxAllowed: building ? building.halfD + building.halfW + 10 : 12,
        nearStore: building ? distanceToCenter <= building.halfD + building.halfW + 10 : false,
        notInside: !game.world.isInsideBuilding(after[0], after[1], 0.5),
      };
    })()`);
    check('Телепорт перемещает игрока', teleport.distance > 20,
      `${JSON.stringify(teleport.before)} → ${JSON.stringify(teleport.after)}`);
    check('Игрок оказывается у своего магазина', teleport.nearStore === true,
      `расстояние до центра: ${teleport.distanceToCenter.toFixed(1)}, порог: ${teleport.maxAllowed.toFixed(1)}`);
    check('Телепорт не оставляет игрока внутри здания', teleport.notInside === true);

    // 6.5. Повторный вход в интерьер
    const interiorPersist = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const game = window.__LAREK.state.game;
      await ui.enterInterior(ui.state.stores[0].id);
      await new Promise((r) => setTimeout(r, 500));
      const store = ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);
      return {
        inside: game.isInsideInterior(),
        id: store.id,
        insideArea: interior ? interior.contains(game.player.position.x, game.player.position.z) : false,
      };
    })()`);
    check('Интерьер открывается повторно', interiorPersist.inside === true);
    check('Игрок оказывается в зоне помещения', interiorPersist.insideArea === true);
    await cdp.evaluate(`window.__LAREK.ui.exitInterior()`);

    // 7. Закупка
    const orderResult = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const store = ui.state.stores[0];
      const supplier = ui.suppliers[0];
      const offers = await window.__LAREK.api.supplierOffers(supplier.id);
      const items = offers.slice(0, 2).map(o => ({ productId: o.productId, quantity: 30 }));
      const supply = await window.__LAREK.api.createSupply(ui.state.player.id, store.id, {
        supplierId: supplier.id, items, deliverImmediately: true,
      });
      await ui.refreshState();
      const stock = await window.__LAREK.api.warehouse(store.id);
      return { status: supply.status, total: supply.totalCost, stock: stock.reduce((s, i) => s + i.quantity, 0) };
    })()`);
    check('Закупка проходит и принимается на склад', orderResult.status === 'DELIVERED', JSON.stringify(orderResult));
    check('Остатки склада выросли', orderResult.stock > 60, `на складе: ${orderResult.stock}`);

    // 8. Продажи
    const tickResult = await cdp.evaluate(`(async () => {
      const r = await window.__LAREK.api.tick(window.__LAREK.ui.state.player.id);
      await window.__LAREK.ui.refreshState();
      return r;
    })()`);
    check('Игровой день продвигается', tickResult.gameDay > 1, `день: ${tickResult.gameDay}`);
    check('Продажи генерируются', Number(tickResult.revenue) > 0, `выручка: ${tickResult.revenue}`);
    check('Аренда списывается', Number(tickResult.expenses) > 0, `расходы: ${tickResult.expenses}`);

    // 9. Автоматизация
    const automation = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const store = ui.state.stores[0];
      const settings = await window.__LAREK.api.updateAutomation(ui.state.player.id, store.id, {
        enabled: true, budgetLimit: 8000, orderMultiplier: 2.0, autoTransfer: false,
      });
      const run = await window.__LAREK.api.runAutomation(ui.state.player.id, store.id);
      await ui.refreshState();
      return { enabled: settings.enabled, orders: run.orders };
    })()`);
    check('Автоматизация включается', automation.enabled === true);
    check('Ручной запуск автозакупки работает', typeof automation.orders === 'number', `заказов: ${automation.orders}`);

    // 10. Улучшение
    const upgrade = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const store = ui.state.stores[0];
      const before = store.warehouseCapacity;
      await window.__LAREK.api.buyUpgrade(ui.state.player.id, store.id, 'WAREHOUSE');
      await ui.refreshState();
      return { before, after: ui.state.stores[0].warehouseCapacity };
    })()`);
    check('Улучшение склада увеличивает вместимость', upgrade.after > upgrade.before,
      `${upgrade.before} → ${upgrade.after}`);

    // 11. Второй магазин
    const secondStore = await cdp.evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const playerId = ui.state.player.id;
      // Несколько игровых дней, чтобы заработать на открытие второй точки
      await window.__LAREK.api.tickMany(playerId, 10);
      await window.__LAREK.api.updateAutomation(playerId, ui.state.stores[0].id, {
        enabled: true, budgetLimit: 20000, orderMultiplier: 2.0, autoTransfer: false,
      });
      await window.__LAREK.api.tickMany(playerId, 6);
      await ui.refreshState();

      const slots = await window.__LAREK.api.storeSlots(playerId);
      const free = slots.filter(s => s.available);
      if (!free.length) return { error: 'нет свободных помещений' };
      const balance = ui.state.player.balance;
      const store = await window.__LAREK.api.openStore(playerId, free[0].buildingId, null);
      await ui.refreshState();
      return { stores: ui.state.stores.length, name: store.name, balanceBefore: balance };
    })()`);
    check('Второй магазин открывается', secondStore.stores === 2, JSON.stringify(secondStore));

    // 12. Сохранение прогресса после перезагрузки
    const beforeReload = await cdp.evaluate(`(() => {
      const ui = window.__LAREK.ui;
      return { id: ui.state.player.id, stores: ui.state.stores.length, day: ui.state.gameDay, balance: ui.state.player.balance };
    })()`);

    await cdp.send('Page.reload', { ignoreCache: false });
    await sleep(1500);

    const continueVisible = await waitFor(
      () => cdp.evaluate(`(() => {
        const b = document.getElementById('continue-btn');
        return b && !b.classList.contains('hidden');
      })()`),
      40000,
    );
    check('После перезагрузки доступна сохранённая игра', Boolean(continueVisible));

    if (continueVisible) {
      await cdp.evaluate(`document.getElementById('continue-btn').click()`);
      const resumed = await waitFor(
        () => cdp.evaluate(`(() => {
          const s = window.__LAREK && window.__LAREK.state;
          return Boolean(s && s.ui && s.ui.state && s.ui.state.player);
        })()`),
        40000,
      );
      check('Сохранённая игра продолжается', Boolean(resumed));

      if (resumed) {
        const afterReload = await cdp.evaluate(`(() => {
          const ui = window.__LAREK.ui;
          return { id: ui.state.player.id, stores: ui.state.stores.length, day: ui.state.gameDay, balance: ui.state.player.balance };
        })()`);
        check('Игрок тот же после перезагрузки', afterReload.id === beforeReload.id,
          `${beforeReload.id} / ${afterReload.id}`);
        check('Магазины сохранены', afterReload.stores === beforeReload.stores,
          `${beforeReload.stores} / ${afterReload.stores}`);
        check('Игровой день сохранён', afterReload.day >= beforeReload.day,
          `${beforeReload.day} / ${afterReload.day}`);
        check('Баланс сохранён', Number(afterReload.balance) === Number(beforeReload.balance),
          `${beforeReload.balance} / ${afterReload.balance}`);
      }
    }

    // 13. Ошибки в консоли
    const criticalErrors = consoleErrors.filter(
      (error) => !/favicon|Failed to load resource: the server responded with a status of 404/i.test(error),
    );
    check('Нет ошибок JavaScript в консоли', criticalErrors.length === 0,
      criticalErrors.slice(0, 3).join(' | '));

    ws.close();
  } finally {
    chrome.kill();
    try {
      rmSync(profileDir, { recursive: true, force: true });
    } catch {
      /* профиль может быть занят */
    }
  }

  const failed = results.filter((entry) => !entry.ok);
  console.log(`\nИтого: ${results.length - failed.length}/${results.length} проверок пройдено`);
  if (failed.length) {
    console.log('Провалено:');
    failed.forEach((entry) => console.log(`  - ${entry.name} ${entry.detail}`));
    process.exit(1);
  }
}

main().catch((error) => {
  console.error('Ошибка теста:', error);
  process.exit(1);
});
