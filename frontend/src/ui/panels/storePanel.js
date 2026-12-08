import { api } from '../../api.js';
import { esc, money, money2, num, pct } from '../dom.js';
import { barChart, doughnutChart, lineChart } from '../charts.js';

const TABS = [
  { id: 'overview', label: 'Обзор' },
  { id: 'interior', label: 'Обустройство' },
  { id: 'warehouse', label: 'Склад' },
  { id: 'assortment', label: 'Ассортимент' },
  { id: 'supplies', label: 'Поставки' },
  { id: 'automation', label: 'Автоматизация' },
  { id: 'upgrades', label: 'Улучшения' },
  { id: 'sales', label: 'Продажи' },
];

const FIXTURE_ICONS = {
  SHELF: '🗄️',
  FRIDGE: '🧊',
  COUNTER: '🧾',
  LIGHT: '💡',
  DECOR: '🪴',
  WAREHOUSE_RACK: '📦',
};

function storeHeader(store, ui) {
  const statusTag = store.status === 'OPEN'
    ? '<span class="tag success">Открыт</span>'
    : '<span class="tag danger">Закрыт</span>';
  const automationTag = store.automationEnabled ? '<span class="tag">Автозакупка</span>' : '';
  return `
    <div class="summary-grid">
      <div class="summary-item"><div class="label">Магазин</div><div class="value" style="font-size:14px">${esc(store.name)} ${statusTag}</div></div>
      <div class="summary-item"><div class="label">Район</div><div class="value" style="font-size:14px">${esc(store.districtName)}</div></div>
      <div class="summary-item"><div class="label">Уровень</div><div class="value">${store.level}</div></div>
      <div class="summary-item"><div class="label">Выручка сегодня</div><div class="value pos">${money(store.revenueToday)}</div></div>
      <div class="summary-item"><div class="label">Выручка всего</div><div class="value">${money(store.revenueTotal)}</div></div>
      <div class="summary-item"><div class="label">На складе</div><div class="value">${num(store.stockUnits)} / ${num(store.warehouseCapacity)}</div></div>
      <div class="summary-item"><div class="label">Позиций</div><div class="value">${store.productsCount}</div></div>
      <div class="summary-item"><div class="label">Аренда в день</div><div class="value neg">−${money(store.rent)}</div></div>
    </div>
    <div class="pill-row">${automationTag}
      <button class="btn btn-sm btn-primary" data-action="enter-interior">Войти в магазин</button>
      <button class="btn btn-sm" data-action="toggle-status" data-store="${store.id}">
        ${store.status === 'OPEN' ? 'Закрыть магазин' : 'Открыть магазин'}
      </button>
      <button class="btn btn-sm" data-action="run-automation" data-store="${store.id}">Выполнить автозакупку</button>
    </div>
  `;
}

function interiorTab(catalog, installed) {
  const cards = catalog
    .map(
      (item) => `
      <div class="card">
        <div class="card-title">${FIXTURE_ICONS[item.type] ?? '📦'} ${esc(item.title)}
          <span class="tag">${item.owned}</span></div>
        <div class="card-sub">${esc(item.description)}</div>
        <div class="kv"><span>Эффект</span><b>${esc(item.effect)}</b></div>
        <div class="kv"><span>Цена</span><b>${money(item.price)}</b></div>
        <div style="margin-top:9px">
          <button class="btn btn-sm" data-action="buy-fixture" data-type="${esc(item.type)}">Купить</button>
        </div>
      </div>`,
    )
    .join('');

  const installedRows = installed.length
    ? installed
        .map(
          (fixture) => `
      <tr>
        <td>${FIXTURE_ICONS[fixture.type] ?? '📦'} ${esc(fixture.title)}</td>
        <td class="num">${money(fixture.cost)}</td>
        <td class="num">${money(fixture.resaleValue)}</td>
        <td class="num">Д${fixture.gameDay}</td>
        <td><button class="btn btn-sm btn-danger" data-action="sell-fixture"
              data-fixture="${fixture.id}">Продать</button></td>
      </tr>`,
        )
        .join('')
    : '<tr><td colspan="5"><div class="empty-state">Зал пока пустой. Купите первый стеллаж.</div></td></tr>';

  return `
    <p class="muted small">Обстановка влияет на экономику: стеллажи расширяют ассортимент,
      холодильники и складские стеллажи добавляют место на складе, касса, свет и декор
      повышают привлекательность магазина.</p>
    <div class="row-actions" style="margin-bottom:14px">
      <button class="btn btn-primary" data-action="enter-interior">Войти в магазин</button>
      <span class="muted small">Установлено предметов: ${installed.length} из 40</span>
    </div>
    <div class="grid-cards">${cards}</div>
    <div class="section-title">Установленная обстановка</div>
    <div class="table-wrap">
      <table class="data">
        <thead><tr><th>Предмет</th><th class="num">Куплено за</th><th class="num">Возврат</th>
          <th class="num">День</th><th></th></tr></thead>
        <tbody>${installedRows}</tbody>
      </table>
    </div>
  `;
}

function warehouseTab(items, store) {
  if (!items.length) {
    return '<div class="empty-state">Склад пуст. Закажите товар у поставщика.</div>';
  }
  const rows = items
    .map(
      (item) => `
      <tr>
        <td>${esc(item.productName)}<br><span class="muted small">${esc(item.categoryCode)}</span></td>
        <td class="num">${num(item.quantity)}</td>
        <td class="num">${num(item.minStock)}</td>
        <td class="num">${num(item.maxStock)}</td>
        <td class="num">${money2(item.avgCost)}</td>
        <td class="num">${money(item.sellingPrice)}</td>
        <td class="num">${money(item.stockValue)}</td>
        <td>
          ${item.lowStock ? '<span class="tag danger">мало</span>' : ''}
          ${item.active ? '' : '<span class="tag">скрыт</span>'}
        </td>
        <td>
          <div class="row-actions">
            <input type="number" min="0" value="${item.minStock}" data-role="min" data-product="${item.productId}" />
            <input type="number" min="1" value="${item.maxStock}" data-role="max" data-product="${item.productId}" />
            <button class="btn btn-sm" data-action="save-stock" data-product="${item.productId}">OK</button>
          </div>
        </td>
      </tr>`,
    )
    .join('');
  return `
    <p class="muted small">Задайте минимальный остаток (порог для автозакупки) и максимальный запас (цель закупки).</p>
    <div class="table-wrap">
      <table class="data">
        <thead><tr>
          <th>Товар</th><th class="num">Остаток</th><th class="num">Мин</th><th class="num">Макс</th>
          <th class="num">Себестоимость</th><th class="num">Цена</th><th class="num">Стоимость</th>
          <th>Статус</th><th>Лимиты</th>
        </tr></thead>
        <tbody>${rows}</tbody>
      </table>
    </div>
  `;
}

function assortmentTab(store, products, items) {
  const inAssortment = new Map(items.map((item) => [item.productId, item]));
  const rows = products
    .map((product) => {
      const entry = inAssortment.get(product.id);
      const active = entry?.active ?? false;
      return `
      <tr>
        <td>${esc(product.name)}</td>
        <td><span class="tag">${esc(product.categoryName)}</span></td>
        <td class="num">${money2(product.purchasePrice)}</td>
        <td class="num">
          <input type="number" min="1" step="1" value="${entry ? Number(entry.sellingPrice) : Number(product.retailPrice)}"
                 data-role="price" data-product="${product.id}" />
        </td>
        <td class="num">${entry ? num(entry.quantity) : 0}</td>
        <td>${active ? '<span class="tag success">в продаже</span>' : '<span class="tag">не в продаже</span>'}</td>
        <td>
          <button class="btn btn-sm" data-action="save-assortment" data-product="${product.id}">
            ${entry ? 'Сохранить' : 'Добавить'}
          </button>
        </td>
      </tr>`;
    })
    .join('');
  return `
    <p class="muted small">Цена влияет на вероятность покупки: чем выше цена относительно эталонной, тем ниже спрос.
      В продаже: ${store.productsCount} позиций.</p>
    <div class="table-wrap">
      <table class="data">
        <thead><tr>
          <th>Товар</th><th>Категория</th><th class="num">Закупка</th><th class="num">Цена продажи</th>
          <th class="num">Остаток</th><th>Статус</th><th></th>
        </tr></thead>
        <tbody>${rows}</tbody>
      </table>
    </div>
  `;
}

function suppliesTab(supplies) {
  if (!supplies.content.length) {
    return '<div class="empty-state">Поставок пока нет. Закажите товар на вкладке «Поставщики».</div>';
  }
  const rows = supplies.content
    .map(
      (supply) => `
      <tr>
        <td>#${supply.id}</td>
        <td>${esc(supply.supplierName)}</td>
        <td><span class="tag ${supply.status === 'DELIVERED' ? 'success' : ''}">${
          supply.status === 'DELIVERED' ? 'Доставлено' : supply.status === 'ORDERED' ? 'В пути' : 'Отменено'
        }</span></td>
        <td class="num">${supply.items.reduce((sum, item) => sum + item.quantity, 0)}</td>
        <td class="num">${money(supply.goodsCost)}</td>
        <td class="num">${money(supply.deliveryFee)}</td>
        <td class="num">${money(supply.totalCost)}</td>
        <td>${supply.source === 'AUTO' ? '<span class="tag">авто</span>' : ''}</td>
        <td>День ${supply.gameDay}</td>
      </tr>`,
    )
    .join('');
  return `
    <div class="table-wrap">
      <table class="data">
        <thead><tr>
          <th>№</th><th>Поставщик</th><th>Статус</th><th class="num">Единиц</th>
          <th class="num">Товар</th><th class="num">Доставка</th><th class="num">Итого</th><th></th><th>День</th>
        </tr></thead>
        <tbody>${rows}</tbody>
      </table>
    </div>
  `;
}

function automationTab(automation) {
  const alerts = automation.alerts.length
    ? `<div class="table-wrap"><table class="data">
        <thead><tr><th>Товар</th><th class="num">Остаток</th><th class="num">Мин</th><th class="num">Макс</th></tr></thead>
        <tbody>${automation.alerts
          .map(
            (alert) => `<tr><td>${esc(alert.productName)}</td>
              <td class="num">${num(alert.quantity)}</td>
              <td class="num">${num(alert.minStock)}</td>
              <td class="num">${num(alert.maxStock)}</td></tr>`,
          )
          .join('')}</tbody>
      </table></div>`
    : '<div class="empty-state">Все остатки в норме.</div>';

  return `
    <div class="form-row">
      <div class="field">
        <label>Автоматические закупки</label>
        <label class="row-actions"><input type="checkbox" id="auto-enabled" ${automation.enabled ? 'checked' : ''} /> включены</label>
      </div>
      <div class="field">
        <label>Лимит бюджета, ₽</label>
        <input type="number" id="auto-budget" min="0" step="100" value="${Number(automation.budgetLimit)}" />
      </div>
      <div class="field">
        <label>Множитель заказа</label>
        <input type="number" id="auto-multiplier" min="1" max="5" step="0.1" value="${Number(automation.orderMultiplier)}" />
      </div>
      <div class="field">
        <label>Автоперемещение</label>
        <label class="row-actions"><input type="checkbox" id="auto-transfer" ${automation.autoTransfer ? 'checked' : ''} /> включено</label>
      </div>
      <button class="btn btn-primary" data-action="save-automation">Сохранить</button>
    </div>
    <p class="muted small">Заказ оформляется, когда остаток опускается до минимального. Целевой запас —
      максимальный остаток, но не меньше «мин × множитель». Сумма ограничена лимитом бюджета и свободными средствами.</p>
    <div class="section-title">Требуют закупки: ${automation.lowStockItems} · оценка ${money(automation.estimatedRestockCost)}</div>
    ${alerts}
  `;
}

function upgradesTab(options) {
  const cards = options
    .map(
      (option) => `
      <div class="card">
        <div class="card-title">${esc(option.title)} <span class="tag">ур. ${option.currentLevel}</span></div>
        <div class="card-sub">${esc(option.description)}</div>
        <div class="kv"><span>Эффект</span><b>${esc(option.effect)}</b></div>
        <div class="kv"><span>Стоимость</span><b>${option.maxed ? '—' : money(option.cost)}</b></div>
        <div style="margin-top:9px">
          ${
            option.maxed
              ? '<span class="tag success">максимум</span>'
              : `<button class="btn btn-sm" data-action="buy-upgrade" data-type="${esc(option.type)}"
                   ${option.affordable ? '' : 'disabled'}>Купить</button>`
          }
        </div>
      </div>`,
    )
    .join('');
  return `<div class="grid-cards">${cards}</div>`;
}

async function salesTab(storeId) {
  const summary = await api.salesSummary(storeId);
  const labels = summary.daily.map((point) => `Д${point.day}`);
  const revenueData = summary.daily.map((point) => Number(point.revenue));
  const profitData = summary.daily.map((point) => Number(point.profit));
  const top = summary.topProducts.slice(0, 8);
  const topLabels = top.map((item) => item.productName);
  const topValues = top.map((item) => Number(item.quantity));

  return {
    body: `
      <div class="summary-grid">
        <div class="summary-item"><div class="label">Выручка</div><div class="value pos">${money(summary.revenue)}</div></div>
        <div class="summary-item"><div class="label">Себестоимость</div><div class="value">${money(summary.cost)}</div></div>
        <div class="summary-item"><div class="label">Прибыль</div><div class="value ${Number(summary.profit) >= 0 ? 'pos' : 'neg'}">${money(summary.profit)}</div></div>
        <div class="summary-item"><div class="label">Дней с продажами</div><div class="value">${summary.daily.length}</div></div>
      </div>
      <div class="chart-box"><canvas id="chart-sales-store"></canvas></div>
      ${top.length ? '<div class="section-title">Топ товаров по количеству</div><div class="chart-box" style="height:200px"><canvas id="chart-top-store"></canvas></div>' : ''}
    `,
    bind() {
      if (labels.length) {
        lineChart('chart-sales-store', labels, [
          { label: 'Выручка', data: revenueData, borderColor: '#4cc9a0', backgroundColor: 'rgba(76,201,160,0.14)', fill: true },
          { label: 'Прибыль', data: profitData, borderColor: '#58a6ff', backgroundColor: 'rgba(88,166,255,0.10)' },
        ]);
      }
      if (top.length) {
        barChart('chart-top-store', topLabels, [
          { label: 'Продано, ед.', data: topValues, backgroundColor: 'rgba(224,182,74,0.72)' },
        ], { plugins: { legend: { display: false } } });
      }
    },
  };
}

function overviewTab(store, items, salesSummary) {
  const low = items.filter((item) => item.lowStock);
  const totalValue = items.reduce((sum, item) => sum + Number(item.stockValue), 0);
  const lowList = low.length
    ? `<div class="table-wrap"><table class="data">
        <thead><tr><th>Товар</th><th class="num">Остаток</th><th class="num">Минимум</th></tr></thead>
        <tbody>${low
          .slice(0, 8)
          .map(
            (item) => `<tr><td>${esc(item.productName)}</td>
              <td class="num">${num(item.quantity)}</td>
              <td class="num">${num(item.minStock)}</td></tr>`,
          )
          .join('')}</tbody>
      </table></div>`
    : '<div class="empty-state">Нехватки товара нет.</div>';

  return `
    ${storeHeader(store)}
    <div class="section-title">Склад: ${money(totalValue)}</div>
    <div class="summary-grid">
      <div class="summary-item"><div class="label">Привлекательность</div><div class="value">${Number(store.attractiveness).toFixed(2)}</div></div>
      <div class="summary-item"><div class="label">Заполненность склада</div><div class="value">${pct(store.stockUnits / Math.max(1, store.warehouseCapacity))}</div></div>
      <div class="summary-item"><div class="label">Позиций с дефицитом</div><div class="value ${low.length ? 'neg' : 'pos'}">${low.length}</div></div>
      <div class="summary-item"><div class="label">День открытия</div><div class="value">${store.gameDayOpened}</div></div>
    </div>
    <div class="progress-track"><div style="width:${Math.min(100, (store.stockUnits / Math.max(1, store.warehouseCapacity)) * 100)}%"></div></div>
    <div class="section-title">Требуют пополнения</div>
    ${lowList}
  `;
}

/**
 * Панель управления магазином. Возвращает { title, tabs, body, bind }.
 */
export async function storePanel(ui, params) {
  const storeId = params.storeId ?? ui.state.stores[0]?.id;
  const store = ui.state.stores.find((candidate) => candidate.id === storeId);
  if (!store) {
    return { title: 'Магазин', tabs: [], body: '<div class="empty-state">Магазин не найден.</div>' };
  }
  const tab = params.tab ?? 'overview';
  const playerId = ui.state.player.id;

  const [items, supplies, automation, upgrades, fixtureCatalog, installedFixtures] = await Promise.all([
    api.warehouse(store.id),
    api.supplies(playerId, store.id, 0, 15),
    api.automation(playerId, store.id),
    api.upgrades(playerId, store.id),
    api.fixtureCatalog(playerId, store.id),
    api.fixtures(playerId, store.id),
  ]);

  let body = '';
  let bind = null;

  if (tab === 'overview') {
    const summary = await api.salesSummary(store.id);
    body = overviewTab(store, items, summary);
  } else if (tab === 'interior') {
    body = interiorTab(fixtureCatalog, installedFixtures);
  } else if (tab === 'warehouse') {
    body = warehouseTab(items, store);
  } else if (tab === 'assortment') {
    body = assortmentTab(store, ui.products, items);
  } else if (tab === 'supplies') {
    body = suppliesTab(supplies);
  } else if (tab === 'automation') {
    body = automationTab(automation);
  } else if (tab === 'upgrades') {
    body = upgradesTab(upgrades);
  } else if (tab === 'sales') {
    const result = await salesTab(store.id);
    body = result.body;
    bind = result.bind;
  }

  return {
    title: `Магазин «${store.name}»`,
    tabs: TABS.map((entry) => ({ ...entry, active: entry.id === tab })),
    body,
    bind,
    store,
    items,
  };
}

export { TABS as STORE_TABS };
