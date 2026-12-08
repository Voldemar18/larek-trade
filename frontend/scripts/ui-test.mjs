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
      }, 30000);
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
      const slots = await window.__LAREK.api.storeSlots(ui.state.player.id);
      const free = slots.filter(s => s.available);
      if (!free.length) return { error: 'нет свободных помещений' };
      const store = await window.__LAREK.api.openStore(ui.state.player.id, free[0].buildingId, null);
      await ui.refreshState();
      return { stores: ui.state.stores.length, name: store.name };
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
