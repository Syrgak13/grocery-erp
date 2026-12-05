// Нагрузочный тест (NFR-001–NFR-005, NFR-007, NFR-061; план Фазы 6). Запуск — infra/load/run.sh.
// Данные — магазин «Береке», созданный infra/demo/generate.sh (5 000 товаров, 3 года, NFR-060).
// 24 кассира (сканирование и продажа до 20 строк) + 6 владельцев (поиск, панель, отчёты, сроки, пополнение)
// = 30 виртуальных пользователей (NFR-061). Пороги p95 — из REQUIREMENTS.md; при нарушении k6 выходит с ошибкой.
import http from 'k6/http'
import { check, sleep } from 'k6'
import { SharedArray } from 'k6/data'

const BASE = __ENV.BASE_URL || 'http://localhost:8088'
const LOGIN = __ENV.DEMO_LOGIN || 'demo'
const PASSWORD = __ENV.DEMO_PASSWORD || 'Demo-Bereke-2026'
const STAFF_PASSWORD = __ENV.STAFF_PASSWORD || 'Kassa-Tokmok-2026'
const DURATION = __ENV.DURATION || '5m'

export const options = {
  scenarios: {
    cashiers: { executor: 'constant-vus', vus: 24, duration: DURATION, exec: 'cashier' },
    owners: { executor: 'constant-vus', vus: 6, duration: DURATION, exec: 'owner' },
  },
  thresholds: {
    'http_req_duration{op:scan}': ['p(95)<300'], // NFR-001
    'http_req_duration{op:sale}': ['p(95)<1000'], // NFR-002 (сервер)
    'http_req_duration{op:search}': ['p(95)<500'], // NFR-003
    'http_req_duration{op:report_month}': ['p(95)<3000'], // NFR-004
    'http_req_duration{op:report_year}': ['p(95)<10000'], // NFR-004
    'http_req_duration{op:dashboard}': ['p(95)<2000'], // NFR-005
    'http_req_duration{op:risk}': ['max<30000'], // NFR-007
    'http_req_duration{op:recommendations}': ['max<5000'], // NFR-007
    'checks{op:sale}': ['rate>0.99'],
    http_req_failed: ['rate<0.01'],
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
}

const json = { 'Content-Type': 'application/json' }

function login(login, password) {
  const r = http.post(`${BASE}/api/v1/auth/login`, JSON.stringify({ login, password }), { headers: json, tags: { op: 'login' } })
  if (r.status !== 200) throw new Error(`вход ${login}: ${r.status} ${r.body}`)
  return r.json('accessToken')
}

export function setup() {
  const owner = login(LOGIN, PASSWORD)
  const cashiers = [login(`${LOGIN}.kassa1`, STAFF_PASSWORD), login(`${LOGIN}.kassa2`, STAFF_PASSWORD)]
  // Перед тестом — поставка 300 штучных товаров по 500 шт: продажи теста не должны упираться в остатки
  // демо-данных (отказ «нет остатка» — правильное поведение, но он не меряет скорость проведения)
  const auth = { headers: { ...json, Authorization: `Bearer ${owner}` }, tags: { op: 'setup' } }
  const products = []
  for (let page = 0; page < 60 && products.length < 300; page++) {
    const r = http.get(`${BASE}/api/v1/products?size=100&page=${page}&active=true`, auth)
    const items = r.json('items') || []
    for (const p of items) {
      if (p.unit === 'PCS' && p.barcodes.length > 0 && products.length < 300) {
        products.push({ id: p.id, barcode: p.barcodes[0].barcode, price: p.retailPrice })
      }
    }
    if (items.length < 100) break
  }
  const suppliers = http.get(`${BASE}/api/v1/suppliers`, auth).json()
  const supplierId = (Array.isArray(suppliers) ? suppliers : suppliers.items)[0].id
  const expiry = new Date(Date.now() + 365 * 86_400_000).toISOString().slice(0, 10)
  for (let from = 0; from < products.length; from += 150) {
    const lines = products.slice(from, from + 150).map((p) => ({ productId: p.id, quantity: '500', unitCost: (Number(p.price) * 0.7).toFixed(4), expiryDate: expiry }))
    const draft = http.post(`${BASE}/api/v1/purchases`, JSON.stringify({ supplierId, lines }), auth)
    if (draft.status !== 201) throw new Error(`приёмка: ${draft.status} ${draft.body}`)
    const posted = http.post(`${BASE}/api/v1/purchases/${draft.json('id')}/post`, JSON.stringify({ confirmSuspiciousExpiry: true }),
      { headers: { ...auth.headers, 'Idempotency-Key': uuid() }, tags: { op: 'setup' } })
    if (posted.status !== 200) throw new Error(`проведение приёмки: ${posted.status} ${posted.body}`)
  }
  return { owner, cashiers, products }
}

const words = new SharedArray('words', () => ['молоко', 'хлеб', 'рис', 'чай', 'сок', 'шоколад', 'мыло', 'вода', 'кефир', 'печенье', 'сахар', 'колбаса'])

function uuid() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16)
  })
}

function pick(list) {
  return list[Math.floor(Math.random() * list.length)]
}

export function cashier(data) {
  const token = data.cashiers[__VU % 2]
  const auth = { Authorization: `Bearer ${token}` }
  // Чек: обычно 1–6 строк, каждый пятый — 20 строк (верхняя граница NFR-002)
  const size = Math.random() < 0.2 ? 20 : 1 + Math.floor(Math.random() * 6)
  const lines = []
  const used = new Set()
  let cents = 0
  while (lines.length < size) {
    const p = pick(data.products)
    if (used.has(p.id)) continue
    used.add(p.id)
    const scan = http.get(`${BASE}/api/v1/products/lookup?barcode=${p.barcode}`, { headers: auth, tags: { op: 'scan' } })
    check(scan, { 'scan 200': (r) => r.status === 200 }, { op: 'scan' })
    lines.push({ productId: p.id, quantity: '1', clientUnitPrice: p.price })
    cents += Math.round(Number(p.price) * 100)
    sleep(0.3 + Math.random() * 0.7)
  }
  const card = Math.random() < 0.35
  const total = (cents / 100).toFixed(2)
  const body = JSON.stringify({
    lines,
    paymentMethod: card ? 'CARD' : 'CASH',
    clientTotal: total,
    ...(card ? {} : { cashReceived: (Math.ceil(cents / 10000) * 100).toFixed(2) }),
  })
  const sale = http.post(`${BASE}/api/v1/sales`, body, { headers: { ...json, ...auth, 'Idempotency-Key': uuid() }, tags: { op: 'sale' } })
  check(sale, { 'sale 201': (r) => r.status === 201 }, { op: 'sale' })
  if (sale.status !== 201 && __ITER < 4) console.warn(`продажа ${sale.status}: ${sale.body.slice(0, 200)}`)
  sleep(2 + Math.random() * 3)
}

function isoDay(offset) {
  const d = new Date(Date.now() + 6 * 3600_000 + offset * 86_400_000)
  return d.toISOString().slice(0, 10)
}

export function owner(data) {
  const auth = { headers: { Authorization: `Bearer ${data.owner}` } }
  const get = (path, op) => {
    const r = http.get(`${BASE}${path}`, { ...auth, tags: { op } })
    check(r, { [`${op} 200`]: (x) => x.status === 200 }, { op })
    return r
  }
  get(`/api/v1/products?q=${encodeURIComponent(pick(words))}&size=20`, 'search')
  sleep(1)
  get('/api/v1/dashboard/owner', 'dashboard')
  sleep(1)
  get(`/api/v1/reports/sales?from=${isoDay(-30)}&to=${isoDay(-1)}&groupBy=DAY`, 'report_month')
  get(`/api/v1/reports/gross-profit?from=${isoDay(-30)}&to=${isoDay(-1)}`, 'report_month')
  get(`/api/v1/reports/pnl?from=${isoDay(-30)}&to=${isoDay(-1)}`, 'report_month')
  sleep(2)
  if (__ITER % 3 === 0) {
    get(`/api/v1/reports/sales?from=${isoDay(-365)}&to=${isoDay(-1)}&groupBy=DAY`, 'report_year')
    get(`/api/v1/reports/gross-profit?from=${isoDay(-365)}&to=${isoDay(-1)}`, 'report_year')
  }
  if (__ITER % 5 === 0) {
    get('/api/v1/expiry/risk', 'risk')
    get('/api/v1/replenishment/recommendations', 'recommendations')
  }
  sleep(3 + Math.random() * 3)
}
