import { api } from './api.js';
import { Game } from './game/game.js';
import { Ui } from './ui/ui.js';
import { qs } from './ui/dom.js';

const STORAGE_KEY = 'larek-trade-player-id';

const state = {
  playerId: null,
  game: null,
  ui: null,
  stateRefreshTimer: null,
  positionTimer: null,
  clockTimer: null,
};

function setLoadingStatus(text) {
  const element = qs('#loading-status');
  if (element) element.textContent = text;
}

function showError(message) {
  const element = qs('#start-error');
  if (element) element.textContent = message;
}

async function bootstrap() {
  setLoadingStatus('Подключение к серверу…');

  const canvas = qs('#scene');
  const game = new Game(canvas);
  state.game = game;
  const ui = new Ui(game);
  state.ui = ui;

  try {
    await api.health();
  } catch (error) {
    setLoadingStatus('Сервер недоступен. Проверьте, что backend запущен.');
    showError(error.message);
    return;
  }

  setLoadingStatus('Загрузка города…');
  const layout = await api.cityLayout();
  game.setLayoutData(layout);
  game.loadCity(layout, null);
  game.player.setEnabled(false);

  await ui.bootstrapData();

  setLoadingStatus('Готово');
  qs('#start-form').classList.remove('hidden');

  const savedId = localStorage.getItem(STORAGE_KEY);
  const continueButton = qs('#continue-btn');
  if (savedId) {
    try {
      const existing = await api.state(Number(savedId));
      continueButton.classList.remove('hidden');
      continueButton.textContent = `Продолжить за «${existing.player.name}» (день ${existing.gameDay})`;
    } catch {
      localStorage.removeItem(STORAGE_KEY);
    }
  }

  qs('#start-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const nameInput = qs('#player-name');
    const name = nameInput.value.trim();
    if (name.length < 2) {
      showError('Имя должно содержать минимум 2 символа');
      return;
    }
    showError('');
    setLoadingStatus('Создание бизнеса…');
    try {
      const gameState = await api.createPlayer(name);
      await enterGame(gameState);
    } catch (error) {
      showError(error.message);
      setLoadingStatus('Готово');
    }
  });

  continueButton.addEventListener('click', async () => {
    try {
      const gameState = await api.state(Number(savedId));
      await enterGame(gameState);
    } catch (error) {
      showError(error.message);
      localStorage.removeItem(STORAGE_KEY);
      continueButton.classList.add('hidden');
    }
  });

  // Рендер сцены и на экране старта — город виден за формой
  game.running = true;
  game.clock.start();
  game.loop();
}

async function enterGame(gameState) {
  const game = state.game;
  const ui = state.ui;
  state.playerId = gameState.player.id;
  localStorage.setItem(STORAGE_KEY, String(gameState.player.id));

  await ui.setState(gameState);
  ui.drawMinimapLegend();

  const layout = await api.cityLayout(gameState.player.id);
  game.setLayoutData(layout);
  game.loadCity(layout, { x: gameState.player.x, z: gameState.player.z });

  qs('#loading-screen').classList.add('hidden');
  qs('#hud').classList.remove('hidden');

  game.onInteract = (interactable) => ui.handleInteract(interactable);
  game.onStoreNear = (interactable) => ui.updateInteractHint(interactable);
  game.onInteriorChange = (store) => {
    if (store) {
      ui.showInteriorHud(store);
    } else {
      ui.hideInteriorHud();
    }
  };
  game.playerPositionListener = (payload) => {
    if (!state.playerId) return;
    api.position(state.playerId, payload).catch(() => {
      /* сохранение позиции не критично */
    });
  };

  game.setPaused(false);
  game.player.setEnabled(true);

  bindGameKeys();
  startTimers();

  ui.toast('Добро пожаловать в город! Подойдите к магазину и нажмите E', 'success', 6000);

  // Восстанавливаем интерьер, если игрок вышел из игры внутри магазина
  if (gameState.player.insideStoreId) {
    const store = gameState.stores.find((entry) => entry.id === gameState.player.insideStoreId);
    if (store) {
      try {
        const fixtures = await api.fixtures(gameState.player.id, store.id);
        game.enterInterior(store, fixtures, store.color);
      } catch {
        /* если не удалось — остаёмся в городе */
      }
    }
  }

  // Первый запуск: показываем обучалку
  ui.startTutorial(false);
}

function bindGameKeys() {
  if (state.keysBound) return;
  state.keysBound = true;

  window.addEventListener('keydown', (event) => {
    const ui = state.ui;
    const game = state.game;
    if (!state.playerId) return;

    const typing = ['INPUT', 'TEXTAREA', 'SELECT'].includes(document.activeElement?.tagName);

    if (event.code === 'Escape') {
      if (ui.currentPanel) {
        ui.closePanel();
        return;
      }
      const pauseVisible = !qs('#pause-menu').classList.contains('hidden');
      ui.togglePause(!pauseVisible);
      return;
    }

    if (typing) return;

    // Цифры 1–9: быстрый телепорт к магазинам
    if (/^Digit[1-9]$/.test(event.code) && !ui.currentPanel) {
      const index = Number(event.code.slice(5)) - 1;
      const store = ui.state?.stores?.[index];
      if (store) {
        ui.teleportToStore(store.id);
        ui.toast(`Переход к «${store.name}»`, 'info', 2200);
      } else {
        ui.toast(`Магазина №${index + 1} нет`, 'warning', 2000);
      }
      return;
    }

    if (event.code === 'KeyE' && !ui.currentPanel) {
      if (game.isInsideInterior()) {
        game.interactInterior();
      } else {
        game.interact();
      }
    }
    if (event.code === 'KeyM' && !ui.currentPanel) {
      ui.openPanel('stores', {});
    }
    if (event.code === 'Tab') {
      event.preventDefault();
      if (!ui.currentPanel) ui.openPanel('store', { storeId: ui.activeStoreId, tab: 'overview' });
    }
  });

  // Клик по сцене захватывает курсор для обзора мышью
  qs('#scene').addEventListener('click', () => {
    if (!state.playerId) return;
    const ui = state.ui;
    if (ui.currentPanel || !qs('#modal-root').classList.contains('hidden')) return;
    if (!qs('#pause-menu').classList.contains('hidden')) return;
    state.game.player?.requestPointerLock();
  });
}

function startTimers() {
  clearInterval(state.stateRefreshTimer);
  clearInterval(state.clockTimer);

  // Обновление HUD и состояния раз в 6 секунд (игровые дни идут на сервере)
  state.stateRefreshTimer = setInterval(async () => {
    if (!state.playerId || state.ui.currentPanel) return;
    try {
      await state.ui.refreshState();
    } catch {
      /* временная ошибка сети — пропускаем цикл */
    }
  }, 6000);

  state.clockTimer = setInterval(() => {
    state.ui.updateClock();
    if (!state.ui.currentPanel && state.ui.state?.player) {
      state.ui.updateStoreMini(state.ui.state.player.currentDistrictCode);
    }
  }, 1000);
}

bootstrap().catch((error) => {
  console.error(error);
  setLoadingStatus(`Ошибка запуска: ${error.message}`);
});

// Отладочная точка входа: используется автотестами интерфейса.
window.__LAREK = {
  state,
  get game() {
    return state.game;
  },
  get ui() {
    return state.ui;
  },
  api,
};

export { state };
