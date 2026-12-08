import { api } from '../api.js';
import { esc, money, money2, num, delegate, qs, setText } from './dom.js';
import { destroyAllCharts } from './charts.js';
import { storePanel } from './panels/storePanel.js';
import {
  catalogPanel,
  financePanel,
  notificationsPanel,
  progressPanel,
  storesPanel,
  suppliersPanel,
} from './panels/businessPanels.js';

const PANELS = {
  store: storePanel,
  stores: storesPanel,
  catalog: catalogPanel,
  suppliers: suppliersPanel,
  finance: financePanel,
  progress: progressPanel,
  notifications: notificationsPanel,
};

const TUTORIAL_KEY = 'larek-tutorial-done';

/**
 * Пошаговая обучалка. Показывается при первом запуске и доступна
 * из меню по кнопке «?». Каждый шаг объясняет одно действие.
 */
const TUTORIAL_STEPS = [
  {
    title: 'Добро пожаловать в город',
    html: `Вы — начинающий предприниматель. У вас есть <b>45 000 ₽</b> и один
      <b>стартовый ларёк</b> в Старом городе.
      <br><br>Ваша цель — превратить ларёк в торговую сеть: закупать товар,
      продавать его, открывать новые магазины и автоматизировать закупки.`,
    hint: 'Город состоит из четырёх районов. У каждого свои цены, аренда и покупатели.',
  },
  {
    title: 'Управление персонажем',
    html: `Двигайтесь по городу и осматривайтесь. Камера следует за персонажем
      от третьего лица.`,
    keys: ['W', 'A', 'S', 'D', 'Shift', 'Пробел'],
    hint: 'W A S D — движение, Shift — бег, Пробел — прыжок. Мышь поворачивает камеру (кликните по сцене), колесо меняет дистанцию.',
  },
  {
    title: 'Подойдите к своему магазину',
    html: `Найдите здание с <b>зелёной светящейся вывеской</b> — это ваш ларёк.
      Подойдите к нему: снизу появится подсказка.`,
    keys: ['E'],
    hint: 'Клавиша E открывает панель управления магазином, когда вы рядом с объектом.',
  },
  {
    title: 'Зайдите внутрь',
    html: `В панели магазина откройте вкладку <b>«Обустройство»</b> и нажмите
      <b>«Войти в магазин»</b>. Вы окажетесь внутри торгового зала, где можно
      расставлять полки, холодильники и кассу.
      <br><br>Выйти обратно — клавиша <b>E</b> у двери.`,
    keys: ['Tab', 'E'],
    hint: 'Tab открывает панель ближайшего магазина. Обстановка сразу влияет на экономику.',
  },
  {
    title: 'Закупите товар',
    html: `Откройте панель <b>«Поставщики»</b>, выберите поставщика, укажите
      количество товара и нажмите <b>«Оформить заказ»</b>.
      <br><br>Заказ приедет на склад магазина, деньги спишутся с баланса.`,
    keys: ['M'],
    hint: 'Клавиша M открывает панель магазинов. Каждый поставщик возит свой ассортимент.',
  },
  {
    title: 'Настройте цены и остатки',
    html: `Во вкладке <b>«Ассортимент»</b> задайте цену продажи: чем ниже цена
      относительно эталонной, тем охотнее покупают.
      <br><br>Во вкладке <b>«Склад»</b> настройте минимальный и максимальный запас —
      это основа автоматизации.`,
    hint: 'Минимальный остаток — порог, при котором сработает автозакупка.',
  },
  {
    title: 'Включите автоматизацию',
    html: `Во вкладке <b>«Автоматизация»</b> включите автозакупки и задайте лимит
      бюджета. Система сама будет заказывать товар, когда он заканчивается.`,
    hint: 'Автоматизация открывается со 2-го уровня бизнеса.',
  },
  {
    title: 'Расширяйте сеть',
    html: `В панели <b>«Магазины»</b> выберите свободное помещение и откройте
      новый магазин. Кнопка <b>«Перейти»</b> телепортирует вас к любой точке сети.
      <br><br>Развивайте бизнес, повышайте уровень и открывайте новые возможности!`,
    keys: ['1', '2', '3'],
    hint: 'Цифры 1–9 телепортируют к магазинам по порядку. Esc — пауза и меню.',
  },
];

/**
 * Контроллер интерфейса: HUD, модальные панели, уведомления и действия.
 * Вся бизнес-логика остаётся на сервере, здесь только представление и вызовы API.
 */
export class Ui {
  constructor(game) {
    this.game = game;
    this.state = null;
    this.products = [];
    this.categories = [];
    this.suppliers = [];
    this.cart = new Map();
    this.currentPanel = null;
    this.params = {};
    this.modalRoot = qs('#modal-root');
    this.modal = qs('#modal');
    this.modalTitle = qs('#modal-title');
    this.modalTabs = qs('#modal-tabs');
    this.modalBody = qs('#modal-body');
    this.toastContainer = qs('#toasts');
    this.pauseMenu = qs('#pause-menu');
    this.busy = false;

    this.bindModalEvents();
    this.bindHudActions();
  }

  /* ------------------------- данные ------------------------- */

  async bootstrapData() {
    const [products, categories, suppliers] = await Promise.all([
      api.products(),
      api.categories(),
      api.suppliers(),
    ]);
    this.products = products;
    this.categories = categories;
    this.suppliers = suppliers;
  }

  async setState(state) {
    this.state = state;
    this.game.setStores(state.stores);
    this.updateHud();
  }
  async refreshState() {
    if (!this.state?.player?.id) return;
    const state = await api.state(this.state.player.id);
    const storesChanged = JSON.stringify(state.stores.map((s) => s.id))
      !== JSON.stringify((this.state.stores ?? []).map((s) => s.id));
    await this.setState(state);
    if (storesChanged) {
      await this.loadAllFixtures();
    }
    return state;
  }

  /* ------------------------- HUD ------------------------- */

  updateHud() {
    if (!this.state) return;
    const { player, progress, stores, gameDay } = this.state;
    setText('hud-balance', money(player.balance));
    setText('hud-day', String(gameDay));
    setText('hud-level', String(progress.level));
    setText('hud-stores', String(stores.length));
    setText('hud-district', this.districtName(player.currentDistrictCode));

    const threshold = progress.experience + progress.experienceToNext;
    setText('xp-text', `${progress.experience} / ${threshold} XP`);
    const fill = qs('#xp-fill');
    if (fill) {
      fill.style.width = `${Math.min(100, threshold > 0 ? (progress.experience / threshold) * 100 : 0)}%`;
    }
    setText('objective-text', this.nextObjective(progress, stores));

    const badge = qs('#notif-badge');
    if (badge) {
      if (this.state.unreadNotifications > 0) {
        badge.textContent = String(this.state.unreadNotifications);
        badge.classList.remove('hidden');
      } else {
        badge.classList.add('hidden');
      }
    }

    this.updateStoreMini(player.currentDistrictCode);
  }

  districtName(code) {
    const district = this.state?.districts?.find((entry) => entry.code === code);
    return district?.name ?? 'Город';
  }

  nextObjective(progress, stores) {
    const next = progress.milestones.find((milestone) => !milestone.achieved);
    if (!next) return 'Все цели выполнены. Развивайте сеть дальше!';
    return `${next.title}: ${next.description}`;
  }

  updateStoreMini(districtCode) {
    const stores = this.state?.stores ?? [];
    if (!stores.length) {
      qs('#mini-store-name').textContent = 'Нет магазинов';
      return;
    }
    const nearest = stores.reduce((best, store) => {
      const distance = Math.hypot(
        store.x - (this.game.player?.position.x ?? 0),
        store.z - (this.game.player?.position.z ?? 0),
      );
      return !best || distance < best.distance ? { store, distance } : best;
    }, null).store;

    this.activeStoreId = nearest.id;
    qs('#mini-store-name').textContent = nearest.name;
    setText('mini-revenue', money(nearest.revenueToday));
    setText('mini-stock', `${num(nearest.stockUnits)} ед.`);
    setText('mini-products', String(nearest.productsCount));
    setText('mini-rent', money(nearest.rent));
    const dot = qs('#mini-dot');
    if (dot) dot.classList.toggle('closed', nearest.status !== 'OPEN');
  }

  updateClock() {
    setText('hud-clock', this.game.getClockLabel());
  }

  /* ------------------------- уведомления ------------------------- */

  toast(message, type = 'info', duration = 4200) {
    if (!this.toastContainer) return;
    const element = document.createElement('div');
    element.className = `toast ${type}`;
    element.textContent = message;
    this.toastContainer.appendChild(element);
    setTimeout(() => {
      element.style.opacity = '0';
      element.style.transition = 'opacity 0.3s';
      setTimeout(() => element.remove(), 320);
    }, duration);
  }

  errorToast(error) {
    this.toast(error?.message ?? 'Неизвестная ошибка', 'error', 6000);
  }

  /* ------------------------- модальные окна ------------------------- */

  bindModalEvents() {
    qs('#modal-close').addEventListener('click', () => this.closePanel());
    this.modalRoot.addEventListener('mousedown', (event) => {
      if (event.target === this.modalRoot) this.closePanel();
    });
    delegate(this.modalTabs, '.tab', 'click', (event, target) => {
      const tab = target.dataset.tab;
      this.params = { ...this.params, tab };
      this.openPanel(this.currentPanel, this.params, true);
    });
    delegate(this.modalBody, '[data-panel]', 'click', (event, target) => {
      this.openPanel(target.dataset.panel, {});
    });
  }

  bindHudActions() {
    document.querySelectorAll('[data-panel]').forEach((button) => {
      if (button.closest('#modal-body')) return;
      button.addEventListener('click', () => {
        this.openPanel(button.dataset.panel, {});
      });
    });

    qs('#btn-notifications')?.addEventListener('click', () => this.openPanel('notifications', {}));
    qs('#btn-help')?.addEventListener('click', () => this.startTutorial(true));
    qs('#btn-pause')?.addEventListener('click', () => this.togglePause(true));
    qs('#btn-resume')?.addEventListener('click', () => this.togglePause(false));
    qs('#mini-open')?.addEventListener('click', () => {
      this.openPanel('store', { storeId: this.activeStoreId, tab: 'overview' });
    });

    qs('#tutorial-next')?.addEventListener('click', () => this.nextTutorialStep());
    qs('#tutorial-prev')?.addEventListener('click', () => this.prevTutorialStep());
    qs('#tutorial-skip')?.addEventListener('click', () => this.finishTutorial());
    qs('#interior-exit')?.addEventListener('click', () => this.exitInterior());
    qs('#interior-setup')?.addEventListener('click', () => {
      const storeId = this.game.insideStore?.id;
      if (storeId) this.openPanel('store', { storeId, tab: 'interior' });
    });
    qs('#interior-back')?.addEventListener('click', () => {
      const storeId = this.game.insideStore?.id;
      if (storeId) this.openPanel('store', { storeId, tab: 'overview' });
    });
    qs('#btn-tutorial')?.addEventListener('click', () => {
      this.togglePause(false);
      this.startTutorial(true);
    });

    delegate(this.modalBody, '[data-action]', 'click', (event, target) => {
      this.handleAction(target.dataset.action, target);
    });
    delegate(this.modalBody, '[data-store-select]', 'click', (event, target) => {
      this.params = { ...this.params, storeId: Number(target.dataset.storeSelect) };
      this.openPanel('stores', this.params);
    });
    delegate(this.modalBody, '[data-open-store]', 'click', (event, target) => {
      this.openPanel('store', { storeId: Number(target.dataset.openStore), tab: 'overview' });
    });
    delegate(this.modalBody, '[data-teleport]', 'click', (event, target) => {
      this.teleportToStore(Number(target.dataset.teleport));
    });
    delegate(this.modalBody, '[data-enter-interior]', 'click', async (event, target) => {
      try {
        await this.enterInterior(Number(target.dataset.enterInterior));
      } catch (error) {
        this.errorToast(error);
      }
    });
    delegate(this.modalBody, '[data-open-slot]', 'click', (event, target) => {
      this.openStoreAtSlot(Number(target.dataset.openSlot));
    });
    delegate(this.modalBody, '[data-category]', 'click', (event, target) => {
      this.params = { ...this.params, category: target.dataset.category };
      this.openPanel('catalog', this.params);
    });
    delegate(this.modalBody, '[data-supplier]', 'click', (event, target) => {
      this.params = { ...this.params, supplierId: Number(target.dataset.supplier) };
      this.openPanel('suppliers', this.params);
    });
    delegate(this.modalBody, 'input[data-role="cart"]', 'change', (event, target) => {
      const supplierId = Number(target.dataset.supplier);
      const productId = Number(target.dataset.product);
      const quantity = Math.max(0, Number(target.value) || 0);
      const cart = this.cart.get(supplierId) ?? new Map();
      if (quantity > 0) cart.set(productId, quantity);
      else cart.delete(productId);
      this.cart.set(supplierId, cart);
      this.openPanel('suppliers', this.params, true);
    });
  }

  togglePause(paused) {
    if (paused) {
      this.pauseMenu.classList.remove('hidden');
      this.game.setPaused(true);
      this.game.player?.exitPointerLock();
    } else {
      this.pauseMenu.classList.add('hidden');
      if (!this.modalRoot.classList.contains('hidden')) return;
      this.game.setPaused(false);
      this.game.player?.requestPointerLock();
    }
  }

  openHelp() {
    this.openPanel('help', {});
  }

  async openPanel(name, params = {}, keepScroll = false) {
    if (name === 'help') {
      this.renderRaw('Как играть', this.helpHtml());
      return;
    }
    const renderer = PANELS[name];
    if (!renderer) {
      this.toast(`Панель «${name}» не найдена`, 'error');
      return;
    }
    if (this.busy) return;
    this.busy = true;
    const previousScroll = this.modalBody.scrollTop;

    try {
      this.game.setPaused(true);
      this.game.player?.exitPointerLock();
      this.currentPanel = name;
      this.params = { ...params };

      const result = await renderer(this, this.params);
      this.renderResult(result);

      this.modalRoot.classList.remove('hidden');
      this.modalBody.scrollTop = keepScroll ? previousScroll : 0;
      destroyAllCharts();
      result.bind?.(this.modalBody);
    } catch (error) {
      this.errorToast(error);
    } finally {
      this.busy = false;
    }
  }

  renderResult(result) {
    this.modalTitle.textContent = result.title ?? 'Панель';
    const tabs = result.tabs ?? [];
    this.modalTabs.innerHTML = tabs
      .map(
        (tab) =>
          `<button class="tab ${tab.active ? 'active' : ''}" data-tab="${esc(tab.id)}">${esc(tab.label)}</button>`,
      )
      .join('');
    this.modalBody.innerHTML = result.body ?? '';
  }

  renderRaw(title, body) {
    this.modalTitle.textContent = title;
    this.modalTabs.innerHTML = '';
    this.modalBody.innerHTML = body;
    this.modalRoot.classList.remove('hidden');
    this.game.setPaused(true);
    this.game.player?.exitPointerLock();
    this.currentPanel = null;
  }

  closePanel() {
    this.modalRoot.classList.add('hidden');
    this.modalBody.innerHTML = '';
    this.modalTabs.innerHTML = '';
    destroyAllCharts();
    this.currentPanel = null;
    if (this.pauseMenu.classList.contains('hidden')) {
      this.game.setPaused(false);
      this.game.player?.requestPointerLock();
    }
  }

  helpHtml() {
    return `
      <div class="section-title">Управление</div>
      <table class="data">
        <tbody>
          <tr><td><kbd>W</kbd><kbd>A</kbd><kbd>S</kbd><kbd>D</kbd></td><td>Движение персонажа</td></tr>
          <tr><td><kbd>Shift</kbd></td><td>Бег</td></tr>
          <tr><td><kbd>Пробел</kbd></td><td>Прыжок</td></tr>
          <tr><td>Мышь</td><td>Поворот камеры (клик по сцене захватывает курсор)</td></tr>
          <tr><td>Колесо</td><td>Приближение и отдаление камеры</td></tr>
          <tr><td><kbd>E</kbd></td><td>Взаимодействие с объектом рядом</td></tr>
          <tr><td><kbd>Esc</kbd></td><td>Пауза и меню</td></tr>
        </tbody>
      </table>
      <div class="section-title">Как построить торговую сеть</div>
      <ol class="muted small" style="line-height:1.9;padding-left:18px">
        <li>Закупите товар у поставщика: панель «Поставщики», выберите поставщика и количество.</li>
        <li>Следите за остатками на вкладке «Склад» и настройте минимальный и максимальный запас.</li>
        <li>Настройте цены в «Ассортименте»: ниже эталонной цены — спрос выше.</li>
        <li>Включите «Автоматизацию», чтобы товар докупался сам при снижении остатка.</li>
        <li>Улучшайте магазин: склад, витрины, ассортимент.</li>
        <li>Откройте новый магазин в другом районе через панель «Магазины».</li>
        <li>Перемещайте товар между магазинами и развивайте сеть.</li>
      </ol>
      <div class="section-title">Игровое время</div>
      <p class="muted small">Один игровой день проходит автоматически. Каждый день магазины продают товар,
        начисляется выручка, списываются аренда и зарплата. Состояние сохраняется в базе данных.</p>
    `;
  }

  /* ------------------------- действия ------------------------- */

  async handleAction(action, target) {
    if (this.busy) return;
    try {
      switch (action) {
        case 'save-stock': {
          const productId = Number(target.dataset.product);
          const row = target.closest('tr');
          const minStock = Number(row.querySelector('[data-role="min"]').value);
          const maxStock = Number(row.querySelector('[data-role="max"]').value);
          await api.updateStock(this.params.storeId, productId, minStock, maxStock);
          this.toast('Лимиты остатков сохранены', 'success');
          await this.refreshState();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'save-assortment': {
          const productId = Number(target.dataset.product);
          const row = target.closest('tr');
          const sellingPrice = Number(row.querySelector('[data-role="price"]').value);
          await api.addAssortment(this.state.player.id, this.params.storeId, { productId, sellingPrice });
          this.toast('Ассортимент обновлён', 'success');
          await this.refreshState();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'toggle-status': {
          const storeId = Number(target.dataset.store);
          const store = this.state.stores.find((entry) => entry.id === storeId);
          await api.setStoreStatus(this.state.player.id, storeId, store.status !== 'OPEN');
          this.toast(store.status === 'OPEN' ? 'Магазин закрыт' : 'Магазин открыт', 'success');
          await this.refreshState();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'buy-upgrade': {
          const type = target.dataset.type;
          await api.buyUpgrade(this.state.player.id, this.params.storeId, type);
          this.toast('Улучшение куплено', 'success');
          await this.refreshState();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'save-automation': {
          const enabled = qs('#auto-enabled').checked;
          const budgetLimit = Number(qs('#auto-budget').value) || 0;
          const orderMultiplier = Number(qs('#auto-multiplier').value) || 1.5;
          const autoTransfer = qs('#auto-transfer').checked;
          await api.updateAutomation(this.state.player.id, this.params.storeId, {
            enabled,
            budgetLimit,
            orderMultiplier,
            autoTransfer,
          });
          this.toast('Настройки автоматизации сохранены', 'success');
          await this.refreshState();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'run-automation': {
          const storeId = Number(target.dataset.store);
          const result = await api.runAutomation(this.state.player.id, storeId);
          this.toast(`Автозакупка: оформлено поставок — ${result.orders}`, 'success');
          await this.refreshState();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'order': {
          await this.placeOrder();
          break;
        }
        case 'clear-cart': {
          const supplierId = this.params.supplierId ?? this.suppliers[0]?.id;
          this.cart.set(supplierId, new Map());
          await this.openPanel('suppliers', this.params, true);
          break;
        }
        case 'withdraw': {
          const amount = Number(qs('#withdraw-amount').value);
          if (!amount || amount <= 0) {
            this.toast('Введите сумму', 'warning');
            return;
          }
          await api.withdraw(this.state.player.id, amount);
          this.toast(`Выведено ${money(amount)}`, 'success');
          await this.refreshState();
          await this.openPanel('finance', this.params, true);
          break;
        }
        case 'read-all': {
          await api.markNotificationsRead(this.state.player.id);
          await this.refreshState();
          await this.openPanel('notifications', this.params, true);
          break;
        }
        case 'buy-fixture': {
          const type = target.dataset.type;
          await api.buyFixture(this.state.player.id, this.params.storeId, type);
          this.toast('Обстановка установлена', 'success');
          await this.refreshState();
          await this.loadAllFixtures();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'sell-fixture': {
          const fixtureId = Number(target.dataset.fixture);
          await api.sellFixture(this.state.player.id, this.params.storeId, fixtureId);
          this.toast('Обстановка продана', 'success');
          await this.refreshState();
          await this.loadAllFixtures();
          await this.openPanel('store', this.params, true);
          break;
        }
        case 'enter-interior': {
          await this.enterInterior(this.params.storeId);
          break;
        }
        case 'exit-interior': {
          await this.exitInterior();
          break;
        }
        case 'teleport': {
          this.teleportToStore(Number(target.dataset.store));
          break;
        }
        case 'tutorial': {
          this.startTutorial(true);
          break;
        }
        default:
          break;
      }
    } catch (error) {
      this.errorToast(error);
    }
  }

  /* ------------------------- интерьер ------------------------- */

  /** Загружает обстановку всех магазинов и передаёт её в 3D-интерьеры. */
  async loadAllFixtures() {
    if (!this.state?.stores?.length) return;
    await Promise.all(
      this.state.stores.map(async (store) => {
        try {
          const fixtures = await api.fixtures(this.state.player.id, store.id);
          this.game.setStoreFixtures(store.id, fixtures);
        } catch {
          /* магазин без обстановки — не критично */
        }
      }),
    );
  }

  /** Вход внутрь магазина: игрок оказывается за дверью в торговом зале. */
  async enterInterior(storeId) {
    const store = this.state.stores.find((entry) => entry.id === storeId);
    if (!store) {
      this.toast('Магазин не найден', 'error');
      return;
    }
    const fixtures = await api.fixtures(this.state.player.id, store.id);
    this.game.setStoreFixtures(store.id, fixtures);
    await api.enterStore(this.state.player.id, store.id).catch(() => null);

    this.closePanel();
    this.game.teleportInsideStore(store);
    this.toast(`Вы вошли в «${store.name}». E у двери — выход на улицу`, 'success', 5000);
    this.showInteriorHud(store);
  }

  /** Выход из магазина: игрок оказывается перед входом. */
  async exitInterior() {
    const store = this.game.insideStore;
    if (!store) return;
    await api.exitStore(this.state.player.id).catch(() => null);
    this.game.teleportToStore(store);
    this.game.exitInterior();
    this.hideInteriorHud();
    this.toast('Вы вышли на улицу', 'info', 2400);
  }

  /** Телепорт к магазину. */
  teleportToStore(storeId) {
    const store = this.state.stores.find((entry) => entry.id === storeId);
    if (!store) return;
    if (this.game.isInsideInterior()) {
      this.hideInteriorHud();
    }
    this.closePanel();
    this.game.teleportToStore(store);
    this.toast(`Вы у магазина «${store.name}»`, 'info', 3000);
  }

  /** Панель внутри интерьера: обстановка и выход. */
  showInteriorHud(store) {
    const panel = qs('#interior-hud');
    if (!panel) return;
    qs('#interior-store-name').textContent = store.name;
    qs('#interior-fixtures').textContent = String(store.fixturesCount ?? 0);
    qs('#interior-assortment').textContent = `${store.productsCount} / ${store.assortmentLimit ?? '—'}`;
    panel.classList.remove('hidden');
  }

  hideInteriorHud() {
    qs('#interior-hud')?.classList.add('hidden');
  }

  /** Обучалка: пошаговое знакомство с управлением. */
  startTutorial(force = false) {
    const tutorial = qs('#tutorial');
    if (!tutorial) return;
    if (!force && localStorage.getItem(TUTORIAL_KEY) === 'done') return;
    this.tutorialStep = 0;
    tutorial.classList.remove('hidden');
    this.renderTutorialStep();
    this.game.setPaused(true);
    this.game.player?.exitPointerLock();
  }

  renderTutorialStep() {
    const steps = TUTORIAL_STEPS;
    const step = steps[this.tutorialStep];
    if (!step) {
      this.finishTutorial();
      return;
    }
    qs('#tutorial-step').textContent = `${this.tutorialStep + 1} / ${steps.length}`;
    qs('#tutorial-title').textContent = step.title;
    qs('#tutorial-text').innerHTML = step.html;
    qs('#tutorial-hint').textContent = step.hint ?? '';
    qs('#tutorial-keys').innerHTML = (step.keys ?? [])
      .map((key) => `<kbd>${esc(key)}</kbd>`)
      .join('');
    qs('#tutorial-prev').disabled = this.tutorialStep === 0;
    qs('#tutorial-next').textContent =
      this.tutorialStep === steps.length - 1 ? 'Начать игру' : 'Далее';
    qs('#tutorial-progress').style.width = `${((this.tutorialStep + 1) / steps.length) * 100}%`;
  }

  nextTutorialStep() {
    if (this.tutorialStep >= TUTORIAL_STEPS.length - 1) {
      this.finishTutorial();
      return;
    }
    this.tutorialStep++;
    this.renderTutorialStep();
  }

  prevTutorialStep() {
    if (this.tutorialStep > 0) {
      this.tutorialStep--;
      this.renderTutorialStep();
    }
  }

  finishTutorial() {
    localStorage.setItem(TUTORIAL_KEY, 'done');
    qs('#tutorial')?.classList.add('hidden');
    this.game.setPaused(false);
    this.game.player?.requestPointerLock();
  }

  async placeOrder() {
    const supplierId = this.params.supplierId ?? this.suppliers[0]?.id;
    const cart = this.cart.get(supplierId);
    const store = this.state.stores.find((candidate) => candidate.id === this.params.storeId)
      ?? this.state.stores[0];
    if (!cart || cart.size === 0) {
      this.toast('Добавьте товары в заказ', 'warning');
      return;
    }
    if (!store) {
      this.toast('Сначала откройте магазин', 'warning');
      return;
    }
    const items = Array.from(cart.entries()).map(([productId, quantity]) => ({ productId, quantity }));
    this.busy = true;
    try {
      const supply = await api.createSupply(this.state.player.id, store.id, {
        supplierId,
        items,
        deliverImmediately: true,
      });
      this.cart.set(supplierId, new Map());
      this.toast(`Поставка принята: ${money(supply.totalCost)}`, 'success');
      await this.refreshState();
      await this.openPanel('store', { storeId: store.id, tab: 'warehouse' }, true);
    } finally {
      this.busy = false;
    }
  }

  async openStoreAtSlot(buildingId) {
    try {
      const store = await api.openStore(this.state.player.id, buildingId, null);
      this.toast(`Магазин «${store.name}» открыт`, 'success');
      await this.refreshState();
      await this.openPanel('store', { storeId: store.id, tab: 'overview' });
    } catch (error) {
      this.errorToast(error);
    }
  }

  /** Обработка нажатия E рядом с объектом. */
  handleInteract(interactable) {
    if (!interactable) return;
    if (interactable.kind === 'exit') {
      this.exitInterior();
      return;
    }
    if (interactable.data?.storeId) {
      this.openPanel('store', { storeId: interactable.data.storeId, tab: 'overview' });
      return;
    }
    if (interactable.data?.businessSlot) {
      this.openPanel('stores', {});
      return;
    }
    if (interactable.type === 'SUPPLIER_DEPOT' && interactable.data?.supplierId) {
      const supplier = this.suppliers.find((entry) => entry.id === interactable.data.supplierId);
      this.openPanel('suppliers', { supplierId: supplier?.id ?? this.suppliers[0]?.id });
      return;
    }
    if (interactable.type === 'WAREHOUSE') {
      const store = this.state.stores[0];
      if (store) this.openPanel('store', { storeId: store.id, tab: 'warehouse' });
      return;
    }
    this.toast(interactable.name ?? 'Объект', 'info');
  }

  updateInteractHint(interactable) {
    const hint = qs('#interact-hint');
    const text = qs('#interact-text');
    if (!hint || !text) return;
    if (!interactable) {
      hint.classList.add('hidden');
      return;
    }
    let label = interactable.name ?? 'Объект';
    if (interactable.data?.storeId) label = `Управлять: ${interactable.name}`;
    else if (interactable.data?.businessSlot) label = 'Открыть магазин здесь';
    else if (interactable.type === 'SUPPLIER_DEPOT') label = `Закупить у «${interactable.name.replace('База «', '').replace('»', '')}»`;
    else if (interactable.type === 'WAREHOUSE') label = 'Складской терминал';
    text.textContent = label;
    hint.classList.remove('hidden');
  }

  drawMinimapLegend() {
    const legend = qs('#minimap-legend');
    if (!legend || !this.state) return;
    legend.innerHTML = this.state.districts
      .map(
        (district) =>
          `<span><i style="background:${district.colorHex}"></i>${esc(district.name.split(' ')[0])}</span>`,
      )
      .join('');
  }
}
