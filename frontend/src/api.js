const BASE = import.meta.env.VITE_API_BASE ?? '/api';

async function request(path, options = {}) {
  const response = await fetch(`${BASE}${path}`, {
    headers: { 'Content-Type': 'application/json', ...(options.headers ?? {}) },
    ...options,
  });
  if (!response.ok) {
    let message = `Ошибка ${response.status}`;
    let code = 'HTTP_ERROR';
    try {
      const body = await response.json();
      message = body.message ?? message;
      code = body.code ?? code;
      if (body.details) {
        const details = Object.values(body.details).join('; ');
        if (details) message = `${message}: ${details}`;
      }
    } catch {
      /* тело не JSON — оставляем стандартное сообщение */
    }
    const error = new Error(message);
    error.code = code;
    error.status = response.status;
    throw error;
  }
  if (response.status === 204) return null;
  return response.json();
}

const get = (path) => request(path);
const post = (path, body) => request(path, { method: 'POST', body: JSON.stringify(body ?? {}) });
const put = (path, body) => request(path, { method: 'PUT', body: JSON.stringify(body ?? {}) });

export const api = {
  health: () => get('/health'),
  config: () => get('/config'),

  createPlayer: (name) => post('/players', { name }),
  listPlayers: () => get('/players'),
  state: (playerId) => get(`/players/${playerId}/state`),
  position: (playerId, payload) => put(`/players/${playerId}/position`, payload),
  withdraw: (playerId, amount) => post(`/players/${playerId}/withdraw`, { amount }),

  cityLayout: (playerId) => get(`/city/layout${playerId ? `?playerId=${playerId}` : ''}`),
  products: () => get('/catalog/products'),
  categories: () => get('/catalog/categories'),
  suppliers: () => get('/suppliers'),
  supplierOffers: (supplierId) => get(`/suppliers/${supplierId}/offers`),

  stores: (playerId) => get(`/players/${playerId}/stores`),
  store: (playerId, storeId) => get(`/players/${playerId}/stores/${storeId}`),
  storeSlots: (playerId, district) =>
    get(`/players/${playerId}/store-slots${district ? `?district=${district}` : ''}`),
  openStore: (playerId, buildingId, name) => post(`/players/${playerId}/stores`, { buildingId, name }),
  setStoreStatus: (playerId, storeId, open) =>
    post(`/players/${playerId}/stores/${storeId}/status?open=${open}`, {}),
  addAssortment: (playerId, storeId, payload) =>
    post(`/players/${playerId}/stores/${storeId}/assortment`, payload),
  upgrades: (playerId, storeId) => get(`/players/${playerId}/stores/${storeId}/upgrades`),
  buyUpgrade: (playerId, storeId, type) =>
    post(`/players/${playerId}/stores/${storeId}/upgrades`, { type }),

  fixtureCatalog: (playerId, storeId) =>
    get(`/players/${playerId}/stores/${storeId}/fixtures/catalog`),
  fixtures: (playerId, storeId) => get(`/players/${playerId}/stores/${storeId}/fixtures`),
  buyFixture: (playerId, storeId, type) =>
    post(`/players/${playerId}/stores/${storeId}/fixtures`, { type }),
  sellFixture: (playerId, storeId, fixtureId) =>
    request(`/players/${playerId}/stores/${storeId}/fixtures/${fixtureId}`, { method: 'DELETE' }),

  enterStore: (playerId, storeId) => post(`/players/${playerId}/stores/${storeId}/enter`, {}),
  exitStore: (playerId) => post(`/players/${playerId}/exit-interior`, {}),

  warehouse: (storeId) => get(`/stores/${storeId}/warehouse`),
  updateStock: (storeId, productId, minStock, maxStock) =>
    put(`/stores/${storeId}/warehouse/${productId}`, { minStock, maxStock }),
  transfer: (playerId, storeId, payload) =>
    post(`/players/${playerId}/stores/${storeId}/transfer`, payload),

  supplies: (playerId, storeId, page = 0, size = 20) =>
    get(`/players/${playerId}/stores/${storeId}/supplies?page=${page}&size=${size}`),
  createSupply: (playerId, storeId, payload) =>
    post(`/players/${playerId}/stores/${storeId}/supplies`, payload),

  sales: (playerId, page = 0, size = 20) =>
    get(`/players/${playerId}/sales?page=${page}&size=${size}`),
  storeSales: (storeId, page = 0, size = 20) =>
    get(`/stores/${storeId}/sales?page=${page}&size=${size}`),
  salesSummary: (storeId, fromDay = 1, toDay = 9999) =>
    get(`/stores/${storeId}/sales/summary?fromDay=${fromDay}&toDay=${toDay}`),

  transactions: (playerId, page = 0, size = 30, type) =>
    get(`/players/${playerId}/transactions?page=${page}&size=${size}${type ? `&type=${type}` : ''}`),
  finance: (playerId, fromDay = 1) => get(`/players/${playerId}/finance?fromDay=${fromDay}`),

  automation: (playerId, storeId) => get(`/players/${playerId}/stores/${storeId}/automation`),
  updateAutomation: (playerId, storeId, payload) =>
    put(`/players/${playerId}/stores/${storeId}/automation`, payload),
  runAutomation: (playerId, storeId) =>
    post(`/players/${playerId}/stores/${storeId}/automation/run`, {}),

  progress: (playerId) => get(`/players/${playerId}/progress`),
  notifications: (playerId, page = 0, size = 20) =>
    get(`/players/${playerId}/notifications?page=${page}&size=${size}`),
  markNotificationsRead: (playerId) => post(`/players/${playerId}/notifications/read`, {}),

  tick: (playerId) => post(`/players/${playerId}/tick`, {}),
  tickMany: (playerId, days) => post(`/players/${playerId}/tick/${days}`, {}),
};

export function formatMoney(value) {
  const number = Number(value ?? 0);
  return `${number.toLocaleString('ru-RU', { minimumFractionDigits: 0, maximumFractionDigits: 0 })} ₽`;
}

export function formatMoneyExact(value) {
  const number = Number(value ?? 0);
  return `${number.toLocaleString('ru-RU', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} ₽`;
}

export function formatNumber(value) {
  return Number(value ?? 0).toLocaleString('ru-RU');
}
