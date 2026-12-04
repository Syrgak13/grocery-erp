import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '@/shared/auth/tokenStore'
import {
  API,
  batch,
  me,
  problem,
  product,
  productPage,
  purchase,
  purchaseLine,
  session,
  staffProduct,
  supplier,
} from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = me()
const staff = me({ id: 2, login: 'bakyt', role: 'STAFF' })
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))),
  http.get(`${API}/suppliers`, () => HttpResponse.json([supplier()])),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('P05 suppliers', () => {
  it('FR-043: owner sees contacts and lead time; ranges are checked before sending', async () => {
    renderApp('/suppliers')
    const row = await screen.findByRole('row', { name: /Шоро/ })
    expect(row).toHaveTextContent('Айбек, +996555000111')
    expect(row).toHaveTextContent('2 дня')

    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: 'Добавить поставщика' }))
    const dialog = await screen.findByRole('dialog')
    await user.type(within(dialog).getByLabelText(/^Название/), 'Нан')
    await user.type(within(dialog).getByLabelText(/^Срок поставки/), '61')
    await user.click(within(dialog).getByRole('button', { name: 'Сохранить' }))
    expect(await within(dialog).findByText('Значение вне допустимого диапазона')).toBeInTheDocument()
  })

  it('FR-047: staff cannot open the suppliers page', async () => {
    server.use(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))))
    renderApp('/suppliers')
    expect(await screen.findByRole('heading', { name: 'Нет доступа к этому разделу' })).toBeInTheDocument()
  })
})

describe('P07 receipt', () => {
  it('FR-051, FR-052: a new receipt is saved, then posted once with an Idempotency-Key', async () => {
    const sent: { draft?: unknown; key?: string | null; flags?: unknown } = {}
    const posted = purchase({
      number: 1,
      status: 'POSTED',
      totalAmount: '924.00',
      lines: [purchaseLine({ batchId: 601, batchNumber: 7 })],
      postedAt: '2026-12-04T05:00:00Z',
      version: 1,
    })
    server.use(
      http.get(`${API}/products`, () => HttpResponse.json(productPage([product({ lastPurchasePrice: '38.5000' })]))),
      http.post(`${API}/purchases`, async ({ request }) => {
        sent.draft = await request.json()
        return HttpResponse.json(purchase({ lines: [purchaseLine()], totalAmount: '924.00' }), { status: 201 })
      }),
      http.post(`${API}/purchases/401/post`, async ({ request }) => {
        sent.key = request.headers.get('Idempotency-Key')
        sent.flags = await request.json()
        return HttpResponse.json(posted)
      }),
      http.get(`${API}/purchases/401`, () => HttpResponse.json(posted)),
    )
    renderApp('/purchases/new')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Добавить товар'), 'кеф')
    await user.click(await screen.findByRole('button', { name: /Кефир 1 л/ }))
    // Цена подставлена из последней закупки (видна только владельцу)
    expect(screen.getByLabelText('Цена закупки')).toHaveValue('38.5')
    await user.type(screen.getByLabelText(/^Количество/), '24')
    await user.type(screen.getByLabelText('Годен до'), '2026-12-14')
    expect(screen.getByText(/Итого/)).toHaveTextContent('924,00')
    await user.click(screen.getByRole('button', { name: 'Провести' }))

    expect(await screen.findByRole('heading', { name: 'Приёмка № 1' })).toBeInTheDocument()
    expect(sent.draft).toEqual({
      supplierId: undefined,
      lines: [{ productId: 101, quantity: '24', unitCost: '38.5', expiryDate: '2026-12-14' }],
    })
    expect(sent.key).toMatch(UUID)
    expect(sent.flags).toEqual({ confirmZeroCost: false, confirmSuspiciousExpiry: false })
    expect(screen.getByText('Партия № 7')).toBeInTheDocument()
  })

  it('FR-055: expiry is required for tracked products before sending', async () => {
    server.use(http.get(`${API}/products`, () => HttpResponse.json(productPage([product()]))))
    renderApp('/purchases/new')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Добавить товар'), 'кеф')
    await user.click(await screen.findByRole('button', { name: /Кефир 1 л/ }))
    await user.type(screen.getByLabelText(/^Количество/), '1,5')
    await user.type(screen.getByLabelText('Цена закупки'), '40')
    await user.click(screen.getByRole('button', { name: 'Сохранить черновик' }))
    expect(await screen.findByText('Штучный товар — целое число')).toBeInTheDocument()
    expect(screen.getByText('Укажите срок годности')).toBeInTheDocument()
  })

  it('AC-PUR-04: a suspicious expiry needs confirmation; the confirmed post uses a new key', async () => {
    const draft = purchase({ lines: [purchaseLine({ expiryDate: '2027-06-01' })], totalAmount: '924.00' })
    let current = draft
    const calls: { key: string | null; body: unknown }[] = []
    server.use(
      http.get(`${API}/purchases/401`, () => HttpResponse.json(current)),
      http.post(`${API}/purchases/401/post`, async ({ request }) => {
        const body = (await request.json()) as { confirmSuspiciousExpiry: boolean }
        calls.push({ key: request.headers.get('Idempotency-Key'), body })
        if (!body.confirmSuspiciousExpiry) {
          return HttpResponse.json(
            problem(422, 'CONFIRMATION_REQUIRED', { params: { warnings: [{ line: 0, code: 'EXPIRY_SUSPICIOUS' }] } }),
            { status: 422 },
          )
        }
        current = { ...draft, status: 'POSTED', number: 2, postedAt: '2026-12-04T05:00:00Z', version: 1 }
        return HttpResponse.json(current)
      }),
    )
    renderApp('/purchases/401')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Провести' }))
    const dialog = await screen.findByRole('alertdialog')
    expect(dialog).toHaveTextContent('Строка 1: срок годности подозрительно далёкий')
    await user.click(within(dialog).getByRole('button', { name: 'Подтвердить и провести' }))

    expect(await screen.findByRole('heading', { name: 'Приёмка № 2' })).toBeInTheDocument()
    expect(calls).toHaveLength(2)
    expect(calls[1]?.body).toEqual({ confirmZeroCost: false, confirmSuspiciousExpiry: true })
    expect(calls[1]?.key).not.toBe(calls[0]?.key)
  })

  it('FR-054: owner cancels a posted receipt; server refusal is shown', async () => {
    const posted = purchase({ number: 3, status: 'POSTED', lines: [purchaseLine({ batchId: 601, batchNumber: 7 })] })
    let key: string | null = null
    server.use(
      http.get(`${API}/purchases/401`, () => HttpResponse.json(posted)),
      http.post(`${API}/purchases/401/cancel`, ({ request }) => {
        key = request.headers.get('Idempotency-Key')
        return HttpResponse.json(problem(409, 'BATCH_ALREADY_USED'), { status: 409 })
      }),
    )
    renderApp('/purchases/401')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Отменить приёмку' }))
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Отменить приёмку' }))
    expect(await screen.findByText(/уже продавали или списывали/)).toBeInTheDocument()
    expect(key).toMatch(UUID)
  })

  it('FR-056: staff without the receive permission sees no receipts', async () => {
    server.use(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))))
    renderApp('/purchases')
    expect(await screen.findByRole('heading', { name: 'Нет доступа к этому разделу' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Приёмка' })).not.toBeInTheDocument()
  })
})

describe('P03a product card: stock, batches, movements', () => {
  it('FR-072, AC-BATCH-06: owner sees on hand, available and the batch purchase price', async () => {
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product({ qtyOnHand: '20.000', available: '17.000' }))),
      http.get(`${API}/products/101/batches`, () =>
        HttpResponse.json([batch(), batch({ id: 602, number: 8, qtyOnHand: '3.000', expired: true, expiryDate: '2026-12-01' })]),
      ),
    )
    renderApp('/catalog/products/101')
    expect(await screen.findByText('Доступно к продаже')).toBeInTheDocument()
    expect(screen.getByText('17 шт')).toBeInTheDocument()
    await userEvent.setup().click(screen.getByRole('tab', { name: 'Партии' }))
    const table = await screen.findByRole('table')
    expect(within(table).getByRole('columnheader', { name: 'Закупочная' })).toBeInTheDocument()
    expect(within(table).getByRole('row', { name: /№ 8/ })).toHaveTextContent('Истёк срок')
  })

  it('AC-BATCH-06, AC-INV-03: staff gets no cost columns in batches and movements', async () => {
    const staffBatch: Partial<ReturnType<typeof batch>> = batch()
    delete staffBatch.unitCost
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))),
      http.get(`${API}/products/101`, () => HttpResponse.json(staffProduct())),
      http.get(`${API}/products/101/batches`, () => HttpResponse.json([staffBatch])),
      http.get(`${API}/movements`, () =>
        HttpResponse.json({
          items: [
            {
              id: 1,
              createdAt: '2026-12-04T04:00:00Z',
              businessDate: '2026-12-04',
              type: 'RECEIPT',
              productId: 101,
              productName: 'Кефир 1 л',
              batchId: 601,
              batchNumber: 7,
              qtyDelta: '24.000',
              qtyAfterProduct: '24.000',
              docType: 'PURCHASE',
              docId: 401,
            },
          ],
          page: 0,
          size: 50,
          totalItems: 1,
          totalPages: 1,
        }),
      ),
    )
    renderApp('/catalog/products/101?tab=batches')
    const batches = await screen.findByRole('table')
    expect(within(batches).queryByRole('columnheader', { name: 'Закупочная' })).not.toBeInTheDocument()
    await userEvent.setup().click(screen.getByRole('tab', { name: 'Движения' }))
    const row = await screen.findByRole('row', { name: /Приёмка/ })
    expect(row).toHaveTextContent('+24')
    expect(screen.queryByRole('columnheader', { name: 'Стоимость' })).not.toBeInTheDocument()
    await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'Приёмка' })).not.toBeInTheDocument())
  })
})
