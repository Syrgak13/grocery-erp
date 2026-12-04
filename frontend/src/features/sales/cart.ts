import Big from 'big.js'
import type { DiscountType, PaymentMethod, ProductView, SaleRequest, SaleRequestLine, Unit } from '@/shared/api/types'

/**
 * Корзина кассы (FR-091–FR-093). Живёт на устройстве (localStorage) вместе с ключом неподтверждённой
 * продажи (FR-097, BR-053): после перезагрузки или обрыва сети её можно отправить ещё раз с тем же ключом.
 * Деньги — только big.js (CLAUDE.md, правило 1); окончательный расчёт делает сервер (`/sales/quote`).
 */
export interface CartLine {
  uid: string
  productId: number
  name: string
  unit: Unit
  /** Цена, которую видел кассир (clientUnitPrice). */
  price: string
  quantity: string
  discount: { type: DiscountType; value: string } | null
  manualBatchId: number | null
}

export interface Cart {
  lines: CartLine[]
  receiptPct: string
}

/** Отправленная, но не подтверждённая сервером продажа: тот же ключ при повторе (BR-050–BR-053). */
export interface PendingSale {
  key: string
  body: SaleRequest
}

export const EMPTY_CART: Cart = { lines: [], receiptPct: '' }
export const MAX_LINES = 100
const MAX_QTY = new Big(9999)

function storageKey(storeId: number, userId: number) {
  return `grocery-erp.pos.v1.${storeId}.${userId}`
}

interface Stored {
  cart: Cart
  pending: PendingSale | null
}

export function loadStored(storeId: number, userId: number): Stored {
  try {
    const raw = localStorage.getItem(storageKey(storeId, userId))
    if (!raw) return { cart: EMPTY_CART, pending: null }
    const parsed = JSON.parse(raw) as Partial<Stored>
    return { cart: parsed.cart && Array.isArray(parsed.cart.lines) ? parsed.cart : EMPTY_CART, pending: parsed.pending ?? null }
  } catch {
    return { cart: EMPTY_CART, pending: null }
  }
}

export function saveStored(storeId: number, userId: number, value: Stored) {
  try {
    if (value.cart.lines.length === 0 && !value.cart.receiptPct && !value.pending) {
      localStorage.removeItem(storageKey(storeId, userId))
    } else {
      localStorage.setItem(storageKey(storeId, userId), JSON.stringify(value))
    }
  } catch {
    // Хранилище недоступно (приватный режим): касса работает, но корзина не переживёт перезагрузку
  }
}

/** Ввод пользователя «1,5» → «1.5»; пробелы убираются. */
export function normalizeDecimal(value: string): string {
  return value.trim().replace(/\s/g, '').replace(',', '.')
}

/** AC-POS-06: штуки — целые 1–9999, вес и объём — > 0 с точностью до 0,001. */
export function quantityValid(value: string, unit: Unit): boolean {
  const text = normalizeDecimal(value)
  const pattern = unit === 'PCS' ? /^\d{1,4}$/ : /^\d{1,4}(\.\d{1,3})?$/
  if (!pattern.test(text)) return false
  const qty = new Big(text)
  return qty.gt(0) && qty.lte(MAX_QTY)
}

function newUid() {
  return crypto.randomUUID()
}

/**
 * Повторный товар без ручной партии и скидки увеличивает строку (P12.1), иначе — новая строка.
 * Пустое количество (весовой товар) — всегда новая строка, вес вводит кассир.
 */
export function addProduct(cart: Cart, product: ProductView, quantity = '1'): Cart {
  const existing = cart.lines.find((line) => line.productId === product.id && !line.manualBatchId && !line.discount)
  if (existing && quantity !== '' && quantityValid(existing.quantity, existing.unit)) {
    const next = new Big(normalizeDecimal(existing.quantity)).plus(quantity)
    return updateLine(cart, existing.uid, { quantity: next.toString() })
  }
  if (cart.lines.length >= MAX_LINES) return cart
  const line: CartLine = {
    uid: newUid(),
    productId: product.id,
    name: product.name,
    unit: product.unit,
    price: product.retailPrice,
    quantity,
    discount: null,
    manualBatchId: null,
  }
  return { ...cart, lines: [...cart.lines, line] }
}

export function updateLine(cart: Cart, uid: string, patch: Partial<CartLine>): Cart {
  return { ...cart, lines: cart.lines.map((line) => (line.uid === uid ? { ...line, ...patch } : line)) }
}

export function removeLine(cart: Cart, uid: string): Cart {
  return { ...cart, lines: cart.lines.filter((line) => line.uid !== uid) }
}

/** Шаг ±1 для кнопок −/+; меньше 1 строка не уходит (для удаления — отдельная кнопка). */
export function stepQuantity(cart: Cart, uid: string, delta: 1 | -1): Cart {
  const line = cart.lines.find((item) => item.uid === uid)
  if (!line || !quantityValid(line.quantity, line.unit)) return cart
  const next = new Big(normalizeDecimal(line.quantity)).plus(delta)
  if (next.lt(1) || next.gt(MAX_QTY)) return cart
  return updateLine(cart, uid, { quantity: next.toString() })
}

/** Новые цены после PRICE_CHANGED (AC-POS-07): `lines` — номер строки с 1, как у сервера. */
export function applyPrices(cart: Cart, prices: { line: number; price: string }[]): Cart {
  return {
    ...cart,
    lines: cart.lines.map((line, index) => {
      const changed = prices.find((item) => item.line === index + 1)
      return changed ? { ...line, price: changed.price } : line
    }),
  }
}

export function cartValid(cart: Cart): boolean {
  return cart.lines.length > 0 && cart.lines.every((line) => quantityValid(line.quantity, line.unit))
}

/** Строки запроса для `/sales/quote` и `/sales`. */
export function requestLines(cart: Cart): SaleRequestLine[] {
  return cart.lines.map((line) => ({
    productId: line.productId,
    quantity: normalizeDecimal(line.quantity),
    clientUnitPrice: line.price,
    ...(line.manualBatchId ? { manualBatchId: line.manualBatchId } : {}),
    ...(line.discount && line.discount.value.trim()
      ? { discount: { type: line.discount.type, value: normalizeDecimal(line.discount.value) } }
      : {}),
  }))
}

export function receiptPct(cart: Cart): string | null {
  const pct = normalizeDecimal(cart.receiptPct)
  return pct && pct !== '0' ? pct : null
}

export function saleRequest(cart: Cart, payment: PaymentMethod, clientTotal: string, cashReceived: string | null): SaleRequest {
  return {
    lines: requestLines(cart),
    receiptDiscountPct: receiptPct(cart),
    paymentMethod: payment,
    clientTotal,
    cashReceived: payment === 'CASH' ? cashReceived : null,
  }
}

/**
 * Предварительный итог на клиенте (AC-POS-11): пока сервер не ответил на quote. Без уценки партий —
 * её знает только сервер, поэтому проведение всегда сверяется с ответом quote.
 */
export function clientTotal(cart: Cart): Big {
  let total = new Big(0)
  for (const line of cart.lines) {
    if (!quantityValid(line.quantity, line.unit)) continue
    const gross = new Big(normalizeDecimal(line.quantity)).times(line.price).round(2, Big.roundHalfUp)
    let discount = new Big(0)
    if (line.discount && line.discount.value.trim() && /^\d+(\.\d+)?$/.test(normalizeDecimal(line.discount.value))) {
      const value = new Big(normalizeDecimal(line.discount.value))
      discount = line.discount.type === 'PERCENT' ? gross.times(value).div(100).round(2, Big.roundHalfUp) : value.round(2, Big.roundHalfUp)
    }
    total = total.plus(gross.minus(discount.gt(gross) ? gross : discount))
  }
  const pct = receiptPct(cart)
  if (pct && /^\d+(\.\d+)?$/.test(pct)) {
    total = total.minus(total.times(pct).div(100).round(2, Big.roundHalfUp))
  }
  return total
}

/** Сдача (AC-POS-05): null, если получено меньше или ввод неверный. */
export function changeDue(total: string, received: string): Big | null {
  const text = normalizeDecimal(received)
  if (!/^\d+(\.\d{1,2})?$/.test(text)) return null
  const change = new Big(text).minus(total)
  return change.lt(0) ? null : change
}
