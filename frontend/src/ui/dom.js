/** Экранирование пользовательских строк перед вставкой в HTML. */
export function esc(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function money(value) {
  const number = Number(value ?? 0);
  return `${Math.round(number).toLocaleString('ru-RU')} ₽`;
}

export function money2(value) {
  const number = Number(value ?? 0);
  return `${number.toLocaleString('ru-RU', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} ₽`;
}

export function num(value) {
  return Number(value ?? 0).toLocaleString('ru-RU');
}

export function pct(value, digits = 0) {
  return `${(Number(value ?? 0) * 100).toFixed(digits)}%`;
}

export function signedMoney(value) {
  const number = Number(value ?? 0);
  const sign = number > 0 ? '+' : '';
  return `${sign}${Math.round(number).toLocaleString('ru-RU')} ₽`;
}

/** Делегирование событий: один обработчик на контейнер. */
export function delegate(root, selector, eventName, handler) {
  root.addEventListener(eventName, (event) => {
    const target = event.target.closest(selector);
    if (target && root.contains(target)) {
      handler(event, target);
    }
  });
}

export function qs(selector, root = document) {
  return root.querySelector(selector);
}

export function qsa(selector, root = document) {
  return Array.from(root.querySelectorAll(selector));
}

export function setText(id, value) {
  const element = document.getElementById(id);
  if (element) element.textContent = value;
}

export function el(tag, className, innerHTML) {
  const element = document.createElement(tag);
  if (className) element.className = className;
  if (innerHTML !== undefined) element.innerHTML = innerHTML;
  return element;
}
