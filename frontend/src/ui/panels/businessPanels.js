import { api } from '../../api.js';
import { esc, money, money2, num, pct } from '../dom.js';
import { barChart, doughnutChart, lineChart } from '../charts.js';

/* ============================ Магазины ============================ */

export async function storesPanel(ui) {
  const playerId = ui.state.player.id;
  const stores = ui.state.stores;

  const storeCards = stores.length
    ? stores
        .map(
          (store) => `
      <div class="card clickable ${ui.params.storeId === store.id ? 'active' : ''}" data-store-select="${store.id}">
        <div class="card-title">${esc(store.name)}</div>
        <div class="card-sub">${esc(store.districtName)} · уровень ${store.level}</div>
        <div class="kv"><span>Выручка сегодня</span><b>${money(store.revenueToday)}</b></div>
        <div class="kv"><span>Склад</span><b>${num(store.stockUnits)} / ${num(store.warehouseCapacity)}</b></div>
        <div class="kv"><span>Позиций</span><b>${store.productsCount}</b></div>
        <div class="kv"><span>Аренда</span><b>${money(store.rent)}</b></div>
        <div style="margin-top:9px">
          ${store.status === 'OPEN' ? '<span class="tag success">открыт</span>' : '<span class="tag danger">закрыт</span>'}
          ${store.lowStockCount ? `<span class="tag danger">${store.lowStockCount} дефицит</span>` : ''}
          ${store.automationEnabled ? '<span class="tag">авто</span>' : ''}
        </div>
        <div class="row-actions" style="margin-top:9px">
          <button class="btn btn-sm" data-teleport="${store.id}" title="Переместиться к магазину">Перейти</button>
          <button class="btn btn-sm" data-enter-interior="${store.id}" title="Зайти внутрь">Внутрь</button>
          <button class="btn btn-sm" data-open-store="${store.id}">Управление</button>
        </div>
      </div>`,
        )
        .join('')
    : '<div class="empty-state">У вас пока нет магазинов.</div>';

  const slots = await api.storeSlots(playerId);
  const freeSlots = slots.filter((slot) => slot.available);
  const slotRows = freeSlots.length
    ? freeSlots
        .slice(0, 24)
        .map(
          (slot) => `
      <tr>
        <td>${esc(slot.districtName)}</td>
        <td>${esc(slot.suggestedName)}</td>
        <td class="num">${money(slot.price)}</td>
        <td class="num">${num(slot.expectedTraffic)}</td>
        <td><button class="btn btn-sm" data-open-slot="${slot.buildingId}">Открыть</button></td>
      </tr>`,
        )
        .join('')
    : '<tr><td colspan="5"><div class="empty-state">Свободных помещений нет.</div></td></tr>';

  return {
    title: 'Торговая сеть',
    tabs: [],
    body: `
      <div class="section-title">Мои магазины (${stores.length})</div>
      <div class="grid-cards">${storeCards}</div>
      <div class="section-title">Открыть новый магазин — свободных помещений: ${freeSlots.length}</div>
      <p class="muted small">Стоимость открытия растёт с каждым новым магазином и зависит от района.
        Деловой центр дороже, но и покупатели там состоятельнее.</p>
      <div class="table-wrap">
        <table class="data">
          <thead><tr><th>Район</th><th>Помещение</th><th class="num">Стоимость</th><th class="num">Проходимость</th><th></th></tr></thead>
          <tbody>${slotRows}</tbody>
        </table>
      </div>
    `,
  };
}

/* ============================ Каталог ============================ */

export async function catalogPanel(ui) {
  const products = ui.products;
  const categories = ui.categories;
  const store = ui.state.stores.find((candidate) => candidate.id === ui.params.storeId) ?? ui.state.stores[0];
  const items = store ? await api.warehouse(store.id) : [];
  const inAssortment = new Map(items.map((item) => [item.productId, item]));
  const filter = ui.params.category ?? 'ALL';

  const filtered = filter === 'ALL' ? products : products.filter((product) => product.categoryCode === filter);

  const rows = filtered
    .map((product) => {
      const entry = inAssortment.get(product.id);
      const margin = product.purchasePrice > 0
        ? ((Number(product.retailPrice) - Number(product.purchasePrice)) / Number(product.purchasePrice)) * 100
        : 0;
      return `
      <tr>
        <td>${esc(product.name)}</td>
        <td><span class="tag">${esc(product.categoryName)}</span></td>
        <td class="num">${money2(product.purchasePrice)}</td>
        <td class="num">${money2(product.retailPrice)}</td>
        <td class="num ${margin >= 40 ? 'pos' : ''}">${margin.toFixed(0)}%</td>
        <td class="num">${entry ? num(entry.quantity) : 0}</td>
        <td>${entry ? '<span class="tag success">в продаже</span>' : '<span class="tag">нет</span>'}</td>
      </tr>`;
    })
    .join('');

  const pills = [
    `<button class="pill ${filter === 'ALL' ? 'active' : ''}" data-category="ALL">Все</button>`,
    ...categories.map(
      (category) =>
        `<button class="pill ${filter === category.code ? 'active' : ''}" data-category="${esc(category.code)}">${esc(category.name)}</button>`,
    ),
  ].join('');

  return {
    title: 'Каталог товаров',
    tabs: [],
    body: `
      <div class="pill-row">${pills}</div>
      <p class="muted small">Товаров: ${filtered.length}. Цены закупки указаны по базовому прайсу;
        фактические цены зависят от поставщика.</p>
      <div class="table-wrap">
        <table class="data">
          <thead><tr>
            <th>Товар</th><th>Категория</th><th class="num">Закупка</th><th class="num">Розница</th>
            <th class="num">Наценка</th><th class="num">На складе</th><th>Статус</th>
          </tr></thead>
          <tbody>${rows}</tbody>
        </table>
      </div>
    `,
  };
}

/* ============================ Поставщики ============================ */

export async function suppliersPanel(ui) {
  const suppliers = ui.suppliers;
  const supplierId = ui.params.supplierId ?? suppliers[0]?.id;
  const supplier = suppliers.find((candidate) => candidate.id === supplierId);
  if (!supplier) {
    return { title: 'Поставщики', tabs: [], body: '<div class="empty-state">Поставщики не найдены.</div>' };
  }
  const offers = await api.supplierOffers(supplier.id);
  const store = ui.state.stores.find((candidate) => candidate.id === ui.params.storeId) ?? ui.state.stores[0];

  const cart = ui.cart.get(supplier.id) ?? new Map();
  let goodsTotal = 0;
  let units = 0;
  for (const [productId, quantity] of cart) {
    const offer = offers.find((entry) => entry.productId === productId);
    if (!offer || quantity <= 0) continue;
    goodsTotal += Number(offer.unitPrice) * quantity;
    units += quantity;
  }
  const deliveryFee = Number(supplier.deliveryFee);
  const grandTotal = goodsTotal + (goodsTotal > 0 ? deliveryFee : 0);

  const rows = offers
    .map((offer) => {
      const quantity = cart.get(offer.productId) ?? 0;
      return `
      <tr>
        <td>${esc(offer.productName)}<br><span class="muted small">${esc(offer.categoryCode)}</span></td>
        <td class="num">${money2(offer.unitPrice)}</td>
        <td class="num">${money2(offer.suggestedRetailPrice)}</td>
        <td class="num">${offer.marginPercent}%</td>
        <td class="num">
          <input type="number" min="0" step="${offer.minQuantity}" value="${quantity}"
                 data-role="cart" data-supplier="${supplier.id}" data-product="${offer.productId}" />
        </td>
        <td class="num">${quantity > 0 ? money2(Number(offer.unitPrice) * quantity) : '—'}</td>
      </tr>`;
    })
    .join('');

  const supplierPills = suppliers
    .map(
      (entry) =>
        `<button class="pill ${entry.id === supplier.id ? 'active' : ''}" data-supplier="${entry.id}">${esc(entry.name)}</button>`,
    )
    .join('');

  return {
    title: 'Поставщики',
    tabs: [],
    body: `
      <div class="pill-row">${supplierPills}</div>
      <div class="summary-grid">
        <div class="summary-item"><div class="label">Поставщик</div><div class="value" style="font-size:14px">${esc(supplier.name)}</div></div>
        <div class="summary-item"><div class="label">Доставка</div><div class="value">${money(supplier.deliveryFee)}</div></div>
        <div class="summary-item"><div class="label">Мин. заказ</div><div class="value">${money(supplier.minOrderValue)}</div></div>
        <div class="summary-item"><div class="label">Срок поставки</div><div class="value">${supplier.leadTimeHours} ч</div></div>
        <div class="summary-item"><div class="label">Надёжность</div><div class="value">${pct(supplier.reliability)}</div></div>
      </div>
      <p class="muted small">${esc(supplier.description ?? '')}</p>
      <div class="table-wrap">
        <table class="data">
          <thead><tr>
            <th>Товар</th><th class="num">Цена</th><th class="num">Реком. розница</th>
            <th class="num">Наценка</th><th class="num">Кол-во</th><th class="num">Сумма</th>
          </tr></thead>
          <tbody>${rows}</tbody>
        </table>
      </div>
      <div class="section-title">Заказ в магазин «${esc(store?.name ?? '—')}»</div>
      <div class="summary-grid">
        <div class="summary-item"><div class="label">Товаров</div><div class="value">${units}</div></div>
        <div class="summary-item"><div class="label">Товар</div><div class="value">${money(goodsTotal)}</div></div>
        <div class="summary-item"><div class="label">Доставка</div><div class="value">${money(goodsTotal > 0 ? deliveryFee : 0)}</div></div>
        <div class="summary-item"><div class="label">Итого</div><div class="value ${goodsTotal >= Number(supplier.minOrderValue) ? 'pos' : 'neg'}">${money(grandTotal)}</div></div>
      </div>
      <div class="row-actions">
        <button class="btn btn-primary" data-action="order" ${units > 0 && store ? '' : 'disabled'}>Оформить заказ</button>
        <button class="btn btn-ghost" data-action="clear-cart">Очистить</button>
      </div>
      ${goodsTotal > 0 && goodsTotal < Number(supplier.minOrderValue)
        ? `<p class="muted small" style="color:#e8b44a">Минимальная сумма заказа — ${money(supplier.minOrderValue)}</p>`
        : ''}
    `,
    supplier,
    offers,
    cart,
  };
}

/* ============================ Финансы ============================ */

export async function financePanel(ui) {
  const playerId = ui.state.player.id;
  const finance = await api.finance(playerId);
  const transactions = await api.transactions(playerId, 0, 40);

  const labels = finance.daily.map((point) => `Д${point.day}`);
  const revenueData = finance.daily.map((point) => Number(point.revenue));
  const profitData = finance.daily.map((point) => Number(point.profit));

  const expenseParts = [
    { label: 'Закупки', value: Number(finance.purchases) },
    { label: 'Аренда', value: Number(finance.rent) },
    { label: 'Зарплаты', value: Number(finance.salaries) },
    { label: 'Открытие', value: Number(finance.openingCosts) },
    { label: 'Улучшения', value: Number(finance.upgradeCosts) },
    { label: 'Вывод', value: Number(finance.withdrawals) },
  ].filter((part) => part.value > 0);

  const txRows = transactions.content
    .map(
      (tx) => `
      <tr>
        <td>Д${tx.gameDay}</td>
        <td>${esc(tx.type)}</td>
        <td>${esc(tx.description ?? '')}</td>
        <td>${esc(tx.storeName ?? '')}</td>
        <td class="num ${Number(tx.amount) >= 0 ? 'pos' : 'neg'}">${Number(tx.amount) >= 0 ? '+' : ''}${money(tx.amount)}</td>
        <td class="num">${money(tx.balanceAfter)}</td>
      </tr>`,
    )
    .join('');

  return {
    title: 'Финансы',
    tabs: [],
    body: `
      <div class="summary-grid">
        <div class="summary-item"><div class="label">Баланс</div><div class="value pos">${money(finance.balance)}</div></div>
        <div class="summary-item"><div class="label">Выручка</div><div class="value">${money(finance.revenue)}</div></div>
        <div class="summary-item"><div class="label">Расходы</div><div class="value neg">${money(finance.totalExpenses)}</div></div>
        <div class="summary-item"><div class="label">Чистый поток</div><div class="value ${Number(finance.netProfit) >= 0 ? 'pos' : 'neg'}">${money(finance.netProfit)}</div></div>
        <div class="summary-item"><div class="label">Товар на складах</div><div class="value">${money(finance.inventoryValue)}</div></div>
        <div class="summary-item"><div class="label">День</div><div class="value">${finance.gameDay}</div></div>
      </div>

      <div class="section-title">Выручка и прибыль по дням</div>
      <div class="chart-box"><canvas id="chart-finance"></canvas></div>

      ${expenseParts.length ? '<div class="section-title">Структура расходов</div><div class="chart-box" style="height:200px"><canvas id="chart-expenses"></canvas></div>' : ''}

      <div class="section-title">Вывод средств</div>
      <div class="form-row">
        <div class="field">
          <label>Сумма, ₽</label>
          <input type="number" id="withdraw-amount" min="1" step="100" placeholder="1000" />
        </div>
        <button class="btn" data-action="withdraw">Вывести</button>
      </div>

      <div class="section-title">Журнал операций</div>
      <div class="table-wrap">
        <table class="data">
          <thead><tr><th>День</th><th>Тип</th><th>Описание</th><th>Магазин</th><th class="num">Сумма</th><th class="num">Баланс</th></tr></thead>
          <tbody>${txRows || '<tr><td colspan="6"><div class="empty-state">Операций пока нет.</div></td></tr>'}</tbody>
        </table>
      </div>
    `,
    bind() {
      if (labels.length) {
        lineChart('chart-finance', labels, [
          { label: 'Выручка', data: revenueData, borderColor: '#4cc9a0', backgroundColor: 'rgba(76,201,160,0.14)', fill: true },
          { label: 'Прибыль', data: profitData, borderColor: '#e0b64a' },
        ]);
      }
      if (expenseParts.length) {
        doughnutChart(
          'chart-expenses',
          expenseParts.map((part) => part.label),
          expenseParts.map((part) => part.value),
          ['#f07178', '#e0b64a', '#58a6ff', '#4cc9a0', '#b07af0', '#8b9bb4'],
        );
      }
    },
  };
}

/* ============================ Прогресс ============================ */

export async function progressPanel(ui) {
  const playerId = ui.state.player.id;
  const progress = await api.progress(playerId);
  const threshold = progress.experience + progress.experienceToNext;
  const ratio = threshold > 0 ? progress.experience / threshold : 0;

  const milestones = progress.milestones
    .map(
      (milestone) => `
      <div class="milestone">
        <div class="milestone-icon ${milestone.achieved ? 'done' : ''}">${milestone.achieved ? '✓' : '○'}</div>
        <div>
          <div class="milestone-title">${esc(milestone.title)}
            ${milestone.achieved ? '<span class="tag success">выполнено</span>' : ''}
            ${!milestone.unlocked && !milestone.achieved ? '<span class="tag">закрыто</span>' : ''}
          </div>
          <div class="milestone-desc">${esc(milestone.description)}</div>
        </div>
      </div>`,
    )
    .join('');

  const featureLabels = {
    BASIC: 'Базовое управление',
    AUTOMATION: 'Автоматизация закупок',
    TRANSFER: 'Перемещение товаров',
    MULTI_DISTRICT: 'Работа в нескольких районах',
    CHAIN: 'Торговая сеть',
    EMPIRE: 'Торговая империя',
  };
  const features = progress.unlockedFeatures
    .map((code) => `<span class="tag success">${esc(featureLabels[code] ?? code)}</span>`)
    .join(' ');

  return {
    title: 'Развитие бизнеса',
    tabs: [],
    body: `
      <div class="summary-grid">
        <div class="summary-item"><div class="label">Уровень</div><div class="value">${progress.level}</div></div>
        <div class="summary-item"><div class="label">Статус</div><div class="value" style="font-size:14px">${esc(progress.levelTitle)}</div></div>
        <div class="summary-item"><div class="label">Всего выручки</div><div class="value pos">${money(progress.totalRevenue)}</div></div>
        <div class="summary-item"><div class="label">Всего прибыли</div><div class="value ${Number(progress.totalProfit) >= 0 ? 'pos' : 'neg'}">${money(progress.totalProfit)}</div></div>
        <div class="summary-item"><div class="label">Открыто магазинов</div><div class="value">${progress.storesOpened}</div></div>
        <div class="summary-item"><div class="label">Улучшений куплено</div><div class="value">${progress.upgradesBought}</div></div>
      </div>
      <div class="progress-track"><div style="width:${Math.min(100, ratio * 100)}%"></div></div>
      <div class="muted small" style="text-align:right;margin-top:4px">
        ${progress.experience} / ${threshold} XP до уровня ${progress.level + 1}
      </div>
      <div class="section-title">Открытые возможности</div>
      <div>${features || '<span class="muted small">Пока только базовые функции</span>'}</div>
      <div class="section-title">Этапы развития</div>
      ${milestones}
    `,
  };
}

/* ============================ Уведомления ============================ */

export async function notificationsPanel(ui) {
  const playerId = ui.state.player.id;
  const page = await api.notifications(playerId, 0, 50);
  const severityLabel = {
    INFO: '<span class="tag">инфо</span>',
    SUCCESS: '<span class="tag success">успех</span>',
    WARNING: '<span class="tag gold">внимание</span>',
    CRITICAL: '<span class="tag danger">критично</span>',
  };
  const rows = page.content
    .map(
      (notification) => `
      <tr>
        <td>${severityLabel[notification.severity] ?? ''}</td>
        <td>${esc(notification.message)}</td>
        <td class="num">Д${notification.gameDay}</td>
      </tr>`,
    )
    .join('');

  return {
    title: 'Уведомления',
    tabs: [],
    body: `
      <div class="row-actions" style="margin-bottom:12px">
        <button class="btn btn-sm" data-action="read-all">Отметить все прочитанными</button>
      </div>
      <div class="table-wrap">
        <table class="data">
          <thead><tr><th>Тип</th><th>Сообщение</th><th class="num">День</th></tr></thead>
          <tbody>${rows || '<tr><td colspan="3"><div class="empty-state">Уведомлений нет.</div></td></tr>'}</tbody>
        </table>
      </div>
    `,
  };
}
