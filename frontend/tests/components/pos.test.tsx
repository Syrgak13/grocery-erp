import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest'
import type { SaleOwnerView, SaleQuote, SaleRequest, StoreStaffView } from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, batch, me, problem, product, session } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = me()
const staff = me({ id: 2, login: 'bakyt', fullName: 'Бакыт Асанов', role: 'STAFF', permissions: [] })
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
const kefir = product({ retailPrice: '55.00', qtyOnHand: '20.000', available: '20.000' })

function quoteFor(body: SaleRequest): SaleQuote {
  const line = body.lines?.[0]
  const qty = line?.quantity ?? '1'
  const total = (Number(qty) * 55).toFixed(2)
  return {
    lines: [
      {
        line: 0,
        productId: 101,
        productName: 'Кефир 1 л',
        unit: 'PCS',
        quantity: qty,
        basePrice: '55.00',
        grossAmount: total,
        markdownAmount: '0.00',
        lineDiscountAmount: '0.00',
        receiptDiscountAmount: '0.00',
        totalAmount: total,
        parts: [],
      },
    ],
    grossAmount: total,
    discountAmount: '0.00',
    totalAmount: total,
    warnings: [{ line: 0, code: 'EXPIRES_SOON' }],
  }
}

function sale(overrides: Partial<SaleOwnerView> = {}): SaleOwnerView {
  return {
    id: 1001,
    number: 12,
    postedAt: '2026-12-04T06:00:00Z',
    businessDate: '2026-12-04',
    cashier: { id: 1, fullName: 'Айгуль Токтосунова' },
    paymentMethod: 'CASH',
    grossAmount: '110.00',
    discountAmount: '0.00',
    totalAmount: '110.00',
    receiptDiscountPct: null,
    cashReceived: '200.00',
    changeAmount: '90.00',
    costAmount: '77.00',
    grossProfit: '33.00',
    lines: [
      {
        lineNo: 1,
        productId: 101,
        productName: 'Кефир 1 л',
        unit: 'PCS',
        quantity: '2.000',
        basePrice: '55.00',
        grossAmount: '110.00',
        markdownAmount: '0.00',
        lineDiscountType: null,
        lineDiscountValue: null,
        lineDiscountAmount: '0.00',
        receiptDiscountAmount: '0.00',
        totalAmount: '110.00',
        allocations: [{ batchId: 601, batchNumber: 7, quantity: '2.000', unitPrice: '55.00', manual: false }],
        unitCost: '38.5000',
        costAmount: '77.00',
        belowCost: false,
      },
    ],
    ...overrides,
  }
}

const store: StoreStaffView = {
  id: 10,
  name: 'Магазин «Береке»',
  address: 'Талас, ул. Ленина, 1',
  currency: 'KGS',
  timeZone: 'Asia/Bishkek',
  staffDiscountLimitPct: '10.00',
} as StoreStaffView

const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))),
  http.get(`${API}/store`, () => HttpResponse.json(store)),
  http.get(`${API}/sales/my-summary`, () => HttpResponse.json({ count: 0, totalAmount: '0.00' })),
  http.get(`${API}/products/favorites`, () => HttpResponse.json([kefir])),
  http.get(`${API}/products/lookup`, ({ request }) =>
    new URL(request.url).searchParams.get('barcode') === '4870001234560'
      ? HttpResponse.json(kefir)
      : HttpResponse.json(problem(404, 'NOT_FOUND'), { status: 404, headers: { 'Content-Type': 'application/problem+json' } }),
  ),
  http.get(`${API}/products`, () => HttpResponse.json({ items: [], page: 0, size: 8, totalItems: 0, totalPages: 0 })),
  http.post(`${API}/sales/quote`, async ({ request }) => HttpResponse.json(quoteFor((await request.json()) as SaleRequest))),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
beforeEach(() => localStorage.clear())
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

async function scanTwoKefirs() {
  const user = userEvent.setup()
  const scanner = await screen.findByLabelText('Штрихкод или название')
  await user.type(scanner, '4870001234560{Enter}')
  await screen.findByText('Кефир 1 л', { selector: 'p' })
  await user.click(screen.getByRole('button', { name: 'Увеличить: Кефир 1 л' }))
  await waitFor(() => expect(screen.getByTestId('pos-total')).toHaveTextContent(/110,00/))
  // Оплата доступна только после ответа сервера на quote (итог сверен)
  await waitFor(() => expect(screen.getByRole('button', { name: /Оплата/ })).toBeEnabled())
  return user
}

describe('POS', () => {
  it('FR-095, AC-POS-05, AC-POS-10: scan, pay cash with change, non-fiscal receipt', async () => {
    const sent: { body?: SaleRequest; key?: string | null } = {}
    server.use(
      http.post(`${API}/sales`, async ({ request }) => {
        sent.key = request.headers.get('Idempotency-Key')
        sent.body = (await request.json()) as SaleRequest
        return HttpResponse.json(sale(), { status: 201 })
      }),
    )
    renderApp('/pos')
    const user = await scanTwoKefirs()
    expect(screen.getByText('Срок истекает сегодня или завтра')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: /Оплата/ }))
    const dialog = await screen.findByRole('dialog')
    const received = within(dialog).getByLabelText('Получено, сом')
    await user.clear(received)
    await user.type(received, '200')
    expect(within(dialog).getByTestId('change')).toHaveTextContent(/90,00/)
    await user.click(within(dialog).getByRole('button', { name: 'Провести' }))

    expect(await screen.findByText('Продажа проведена')).toBeInTheDocument()
    expect(sent.key).toMatch(UUID)
    expect(sent.body).toEqual({
      lines: [{ productId: 101, quantity: '2', clientUnitPrice: '55.00' }],
      receiptDiscountPct: null,
      paymentMethod: 'CASH',
      clientTotal: '110.00',
      cashReceived: '200',
    })
    expect(screen.getAllByText('Не является фискальным чеком')).toHaveLength(2)
    expect(within(document.getElementById('print-receipt') as HTMLElement).getByText('Магазин «Береке»')).toBeInTheDocument()
    expect(localStorage.length).toBe(0)
  })

  it('AC-POS-04: after a network drop the sale is resent with the same key, also after reload', async () => {
    const keys: (string | null)[] = []
    let online = false
    server.use(
      http.post(`${API}/sales`, ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'))
        return online ? HttpResponse.json(sale(), { status: 201 }) : HttpResponse.error()
      }),
    )
    const first = renderApp('/pos')
    const user = await scanTwoKefirs()
    await user.click(screen.getByRole('button', { name: /Оплата/ }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Провести' }))
    expect(await screen.findByText('Продажа не подтверждена')).toBeInTheDocument()
    first.unmount()

    // Перезагрузка страницы: корзина и ключ восстановлены с устройства
    online = true
    renderApp('/pos')
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Отправить ещё раз' }))
    expect(await screen.findByText('Продажа проведена')).toBeInTheDocument()
    expect(keys).toHaveLength(2)
    expect(keys[0]).toMatch(UUID)
    expect(keys[1]).toBe(keys[0])
  })

  it('BR-042: CONCURRENCY_RETRY is retried with the same key', async () => {
    const keys: (string | null)[] = []
    server.use(
      http.post(`${API}/sales`, ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'))
        return keys.length === 1
          ? HttpResponse.json(problem(409, 'CONCURRENCY_RETRY'), { status: 409, headers: { 'Content-Type': 'application/problem+json' } })
          : HttpResponse.json(sale(), { status: 201 })
      }),
    )
    renderApp('/pos')
    const user = await scanTwoKefirs()
    await user.click(screen.getByRole('button', { name: /Оплата/ }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Провести' }))
    expect(await screen.findByText('Продажа проведена', {}, { timeout: 3000 })).toBeInTheDocument()
    expect(keys).toHaveLength(2)
    expect(keys[1]).toBe(keys[0])
  })

  it('AC-POS-07: PRICE_CHANGED updates the price and asks to confirm again', async () => {
    let attempts = 0
    server.use(
      http.post(`${API}/sales`, () => {
        attempts++
        return HttpResponse.json(
          problem(409, 'PRICE_CHANGED', { params: { lines: [{ line: 1, productId: 101, price: '60.00' }], total: '120.00' } }),
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        )
      }),
    )
    renderApp('/pos')
    const user = await scanTwoKefirs()
    await user.click(screen.getByRole('button', { name: /Оплата/ }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Провести' }))
    expect(await screen.findByText('Цены изменились. Проверьте чек и подтвердите оплату ещё раз.')).toBeInTheDocument()
    expect(screen.getByText(/60,00/)).toBeInTheDocument()
    expect(attempts).toBe(1)
    expect(screen.queryByText('Продажа не подтверждена')).not.toBeInTheDocument()
  })

  it('AC-POS-02: a stock shortage from quote is shown on the line and payment is disabled', async () => {
    server.use(
      http.post(`${API}/sales/quote`, () =>
        HttpResponse.json(
          problem(409, 'STOCK_INSUFFICIENT', {
            params: { productId: 101, productName: 'Кефир 1 л', available: '1.000' },
            errors: [{ field: 'lines[0].quantity', code: 'STOCK_INSUFFICIENT' }],
          }),
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    )
    renderApp('/pos')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Штрихкод или название'), '4870001234560{Enter}')
    expect(await screen.findByText('Доступно только 1 шт. Уменьшите количество.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Оплата/ })).toBeDisabled()
  })
})

describe('Sales history', () => {
  it('FR-099: staff sees own sales without profit; owner card shows batches and cost', async () => {
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))),
      http.get(`${API}/sales`, () =>
        HttpResponse.json({
          items: [
            {
              id: 1001,
              number: 12,
              postedAt: '2026-12-04T06:00:00Z',
              businessDate: '2026-12-04',
              cashier: { id: 2, fullName: 'Бакыт Асанов' },
              paymentMethod: 'CARD',
              lineCount: 1,
              totalAmount: '110.00',
              discountAmount: '0.00',
            },
          ],
          page: 0,
          size: 20,
          totalItems: 1,
          totalPages: 1,
        }),
      ),
    )
    const view = renderApp('/sales')
    expect(await screen.findByText('Ваши продажи за сегодня')).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: '12' })).toBeInTheDocument()
    expect(screen.queryByText('Прибыль, сом')).not.toBeInTheDocument()
    view.unmount()

    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))),
      http.get(`${API}/sales/1001`, () => HttpResponse.json(sale())),
    )
    renderApp('/sales/1001')
    expect(await screen.findByRole('heading', { name: 'Продажа № 12' })).toBeInTheDocument()
    expect(screen.getByText('№ 7: 2 по 55,00')).toBeInTheDocument()
    expect(screen.getByText('Себестоимость, сом')).toBeInTheDocument()
  })
})

describe('Batch markdown', () => {
  it('FR-064: the owner sets a markdown price from the product card', async () => {
    let sent: unknown
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product({ qtyOnHand: '20.000', available: '20.000' }))),
      http.get(`${API}/products/101/batches`, () => HttpResponse.json([batch()])),
      http.put(`${API}/batches/601/markdown`, async ({ request }) => {
        sent = await request.json()
        return HttpResponse.json(batch({ markdownPrice: '30.00' }))
      }),
    )
    renderApp('/catalog/products/101?tab=batches')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Уценить' }))
    const dialog = await screen.findByRole('alertdialog')
    await user.type(within(dialog).getByLabelText('Цена уценки, сом'), '30,00')
    await user.click(within(dialog).getByRole('button', { name: 'Уценить' }))
    expect(await screen.findByText('Уценка задана')).toBeInTheDocument()
    expect(sent).toEqual({ price: '30.00' })
  })
})
