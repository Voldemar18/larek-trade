/**
 * Скриншоты ключевых состояний игры: город, вход в магазин, интерьер с мебелью.
 * Запуск: node scripts/screenshots.mjs [url] [outDir]
 */
import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const URL_TARGET = process.argv[2] ?? 'http://localhost:18080/';
const OUT_DIR = process.argv[3] ?? 'screenshots';
const PORT = 9337;
const CHROME = [
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
].find((p) => existsSync(p));

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function main() {
  if (!CHROME) {
    console.error('Chrome не найден');
    process.exit(2);
  }
  mkdirSync(OUT_DIR, { recursive: true });
  const profile = mkdtempSync(join(tmpdir(), 'larek-shot-'));
  const chrome = spawn(CHROME, [
    '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${profile}`,
    '--no-first-run', '--enable-unsafe-swiftshader', '--use-gl=angle', '--use-angle=swiftshader',
    '--window-size=1440,900', '--hide-scrollbars', 'about:blank',
  ], { stdio: 'ignore' });

  let ws;
  try {
    let version = null;
    for (let i = 0; i < 80 && !version; i++) {
      await sleep(300);
      try {
        const r = await fetch(`http://127.0.0.1:${PORT}/json/version`);
        if (r.ok) version = await r.json();
      } catch {}
    }
    const targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
    const page = targets.find((t) => t.type === 'page');
    ws = new WebSocket(page.webSocketDebuggerUrl);
    await new Promise((res) => ws.addEventListener('open', res, { once: true }));

    let id = 0;
    const pending = new Map();
    ws.addEventListener('message', (e) => {
      const m = JSON.parse(e.data);
      if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
    });
    const send = (method, params = {}) => new Promise((res) => {
      const i = ++id; pending.set(i, res); ws.send(JSON.stringify({ id: i, method, params }));
    });
    const evaluate = async (expr) => {
      const r = await send('Runtime.evaluate', { expression: expr, awaitPromise: true, returnByValue: true });
      return r.result?.result?.value ?? r.result?.exceptionDetails?.exception?.description;
    };
    const shot = async (name) => {
      const r = await send('Page.captureScreenshot', { format: 'png' });
      writeFileSync(join(OUT_DIR, `${name}.png`), Buffer.from(r.result.data, 'base64'));
      console.log(`saved ${name}.png`);
    };

    await send('Runtime.enable');
    await send('Page.enable');
    await send('Emulation.setDeviceMetricsOverride', {
      width: 1440, height: 900, deviceScaleFactor: 1, mobile: false,
    });
    await send('Page.navigate', { url: URL_TARGET });

    // Ждём загрузку города
    for (let i = 0; i < 100; i++) {
      const ready = await evaluate(`Boolean(window.__LAREK?.state?.game?.world?.buildingBoxes?.length)`);
      if (ready) break;
      await sleep(300);
    }
    await sleep(1500);
    await shot('01-start-screen');

    // Создаём игрока
    await evaluate(`(() => {
      document.getElementById('player-name').value = 'Скрин' + Math.floor(Math.random()*10000);
      document.getElementById('start-form').dispatchEvent(new Event('submit', {cancelable:true,bubbles:true}));
    })()`);
    for (let i = 0; i < 100; i++) {
      const inGame = await evaluate(`Boolean(window.__LAREK?.ui?.state?.player?.id)`);
      if (inGame) break;
      await sleep(300);
    }
    await sleep(1200);
    await shot('02-tutorial');

    // Закрываем обучалку
    await evaluate(`window.__LAREK.ui.finishTutorial()`);
    await sleep(800);

    // Вид города у магазина
    await evaluate(`(() => {
      const ui = window.__LAREK.ui;
      const game = window.__LAREK.state.game;
      ui.teleportToStore(ui.state.stores[0].id);
      game.player.yaw = Math.PI;
      game.player.pitch = 0.30;
      game.player.cameraDistance = 13;
      game.player.updateCamera(0);
    })()`);
    await sleep(1200);
    await shot('03-store-outside');

    // Покупаем обстановку и заходим внутрь
    await evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      const pid = ui.state.player.id;
      const sid = ui.state.stores[0].id;
      ui.state.player.balance = 500000;
      for (const type of ['SHELF','SHELF','SHELF','FRIDGE','FRIDGE','COUNTER','DECOR','DECOR','LIGHT','LIGHT','WAREHOUSE_RACK','WAREHOUSE_RACK']) {
        try { await window.__LAREK.api.buyFixture(pid, sid, type); } catch {}
      }
      await ui.refreshState();
      await ui.loadAllFixtures();
      await ui.enterInterior(sid);
    })()`);
    await sleep(1800);
    await shot('04-interior-door');

    // Внутри: вид от двери
    await evaluate(`(() => {
      const game = window.__LAREK.state.game;
      game.player.pitch = 0.10;
      game.player.cameraDistance = 6.5;
      game.player.updateCamera(0);
    })()`);
    await sleep(1000);
    await shot('05-interior-inside');

    // Вид от кассы на дверь
    await evaluate(`(() => {
      const game = window.__LAREK.state.game;
      const store = window.__LAREK.ui.state.stores[0];
      const interior = game.world.interiors.get(store.buildingId);
      const b = interior.building;
      game.player.setPosition(b.x - 1.5, 0, b.z - b.halfD + 2.0);
      game.player.yaw = Math.PI;
      game.player.pitch = 0.12;
      game.player.cameraDistance = 6.0;
      game.player.updateCamera(0);
    })()`);
    await sleep(1200);
    await shot('06-interior-back');

    // Панель обустройства
    await evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      await ui.openPanel('store', { storeId: ui.state.stores[0].id, tab: 'interior' });
    })()`);
    await sleep(1400);
    await shot('07-fixtures-panel');

    // Панель магазинов с телепортом
    await evaluate(`(async () => {
      const ui = window.__LAREK.ui;
      await ui.openPanel('stores', {});
    })()`);
    await sleep(1200);
    await shot('08-stores-panel');

    console.log('done');
  } finally {
    try { ws?.close(); } catch {}
    chrome.kill();
    try { rmSync(profile, { recursive: true, force: true }); } catch {}
  }
}

main().catch((e) => { console.error(e); process.exit(1); });
