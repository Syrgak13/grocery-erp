import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import type {
  ExpectedDeliveries,
  ExpiryActions,
  ProductReplenishmentView,
  PurchaseOrderView,
  ReceiptTemplate,
  ReplenishmentExplanation,
  ReplenishmentItem,
  ReplenishmentRecommendations,
  ReplenishmentSummary,
  RiskBatchOwner,
} from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, product, problem, session, supplier } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

function explanation(overrides: Partial<ReplenishmentExplanation['params']> = {}): ReplenishmentExplanation {
  return {
    code: 'REPLENISHMENT_EXPLANATION',
    params: {
      D: '5.0000',
      periodDays: 28,
      L: 2,
      R: 7,
      safetyDays: 2,
      SS: '10.000',
      ROP: '20.000',
      T: '55.000',
      stock: '12.000',
      expiringBeforeDelivery: '2.000',
      A: '10.000',
      E: '0.000',
      expected: [],
      need: '45.000',
      multiple: '12.000',
      minOrder: '24.000',
      cap: null,
      result: '48.000',
      recommended: true,
      flags: ['URGENT'],
      ...overrides,
    },
  }
}

function item(overrides: Partial<ReplenishmentItem> = {}): ReplenishmentItem {
  return {
    product: { id: 101, code: 1, name: 'Кефир 1 л', unit: 'PCS' },
    supplier: { id: 301, name: 'ОсОО «Шоро»' },
    supplierSource: 'LAST_PURCHASE',
    recommended: true,
    quantity: '48.000',
    urgent: true,
    lowData: false,
    flags: ['URGENT'],
    explanation: explanation(),
    ...overrides,
  }
}

const recommendations: ReplenishmentRecommendations = {
  today: '2026-12-05',
  total: 2,
  urgent: 1,
  groups: [
    { supplier: { id: 301, name: 'ОсОО «Шоро»' }, items: [item()] },
    {
      supplier: null,
      items: [
        item({
          product: { id: 102, code: 2, name: 'Хлеб', unit: 'PCS' },
          supplier: null,
          supplierSource: 'NONE',
          quantity: '10.000',
          urgent: false,
          lowData: true,
          flags: ['LOW_DATA'],
          explanation: explanation({ result: '10.000', flags: ['LOW_DATA'] }),
        }),
      ],
    },
  ],
}

function order(overrides: Partial<PurchaseOrderView> = {}): PurchaseOrderView {
  return {
    id: 900,
    number: 7,
    status: 'DRAFT',
    supplier: { id: 301, name: 'ОсОО «Шоро»' },
    expectedDate: null,
    overdueDays: 0,
    comment: null,
    lines: [
      {
        id: 1,
        lineNo: 1,
        productId: 101,
        productName: 'Кефир 1 л',
        unit: 'PCS',
        orderedQty: '36.000',
        receivedQty: '0.000',
        cancelledQty: '0.000',
        expectedQty: '36.000',
        recommendedQty: '48.000',
        explanation: explanation(),
      },
    ],
    createdAt: '2026-12-05T04:00:00Z',
    orderedAt: null,
    closedAt: null,
    version: 0,
    ...overrides,
  }
}

const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me()))),
  http.get(`${API}/replenishment/recommendations`, () => HttpResponse.json(recommendations)),
  http.get(`${API}/suppliers`, () => HttpResponse.json([supplier(), supplier({ id: 302, name: 'Хлебозавод' })])),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('Пополнение и заказы поставщику (Sprint 9)', () => {
  it('AC-REPL-05, AC-REPL-10: groups by supplier, «Без поставщика» separately, explanation in numbers', async () => {
    const user = userEvent.setup()
    renderApp('/replenishment')
    const [first, second] = await screen.findAllByTestId('replenishment-group')
    if (!first || !second) throw new Error('two groups expected')
    expect(within(first).getByRole('heading', { name: 'ОсОО «Шоро»' })).toBeInTheDocument()
    expect(within(second).getByRole('heading', { name: 'Без поставщика' })).toBeInTheDocument()
    expect(within(first).getByText('Срочно')).toBeInTheDocument()
    expect(within(second).getByText('Мало данных')).toBeInTheDocument()
    await user.click(within(first).getByRole('button', { name: 'Почему столько' }))
    expect(screen.getByText('Средние продажи — 5 в день за 28 дн.')).toBeInTheDocument()
    expect(screen.getByText('Не хватает: 55 − (10 + 0) = 45.')).toBeInTheDocument()
    expect(screen.getByText('С кратностью 12 и минимальным заказом 24 — 48.')).toBeInTheDocument()
  })

  it('AC-PUR-12, FR-194: the owner changes the quantity and creates an order from the group', async () => {
    let body: unknown = null
    server.use(
      http.post(`${API}/replenishment/orders`, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json({ orderId: 900 }, { status: 201 })
      }),
      http.get(`${API}/purchase-orders/900`, () => HttpResponse.json(order())),
    )
    const user = userEvent.setup()
    renderApp('/replenishment')
    const group = (await screen.findAllByTestId('replenishment-group'))[0]
    if (!group) throw new Error('group expected')
    const qty = within(group).getByLabelText('Количество Кефир 1 л')
    expect(qty).toHaveValue('48')
    await user.clear(qty)
    await user.type(qty, '36')
    await user.click(within(group).getByRole('button', { name: 'Создать заказ' }))
    await waitFor(() => expect(body).toEqual({ supplierId: 301, lines: [{ productId: 101, quantity: '36' }] }))
    expect(await screen.findByRole('heading', { name: 'Заказ № 7' })).toBeInTheDocument()
    expect(screen.getByText('изменено: рекомендовано 48')).toBeInTheDocument()
  })

  it('AC-REPL-10: an order for products without a supplier needs a chosen supplier', async () => {
    let body: unknown = null
    server.use(
      http.post(`${API}/replenishment/orders`, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json({ orderId: 900 }, { status: 201 })
      }),
      http.get(`${API}/purchase-orders/900`, () => HttpResponse.json(order())),
    )
    const user = userEvent.setup()
    renderApp('/replenishment')
    const group = (await screen.findAllByTestId('replenishment-group'))[1]
    if (!group) throw new Error('group expected')
    const create = within(group).getByRole('button', { name: 'Создать заказ' })
    expect(create).toBeDisabled()
    await user.selectOptions(within(group).getByLabelText('Поставщик'), '302')
    await user.click(create)
    await waitFor(() => expect(body).toEqual({ supplierId: 302, lines: [{ productId: 102, quantity: '10' }] }))
  })

  it('FR-057: a draft is marked as ordered with the expected date', async () => {
    let body: unknown = null
    let current = order()
    server.use(
      http.get(`${API}/purchase-orders/900`, () => HttpResponse.json(current)),
      http.post(`${API}/purchase-orders/900/order`, async ({ request }) => {
        body = await request.json()
        current = order({ status: 'ORDERED', expectedDate: '2026-12-08', version: 1 })
        return HttpResponse.json(current)
      }),
    )
    const user = userEvent.setup()
    renderApp('/purchase-orders/900')
    await user.click(await screen.findByRole('button', { name: 'Заказано' }))
    const dialog = await screen.findByRole('dialog')
    const date = within(dialog).getByLabelText('Ожидаемая дата')
    await user.clear(date)
    await user.type(date, '2026-12-08')
    await user.click(within(dialog).getByRole('button', { name: 'Подтвердить' }))
    await waitFor(() => expect(body).toEqual({ expectedDate: '2026-12-08' }))
    expect(await screen.findByRole('link', { name: 'Принять по заказу' })).toHaveAttribute('href', '/purchases/new?order=900')
  })

  it('AC-PUR-09, FR-058: expected deliveries show overdue days; receipt by order keeps the supplier and links the order', async () => {
    const expected: ExpectedDeliveries = {
      today: '2026-12-05',
      items: [
        {
          orderId: 900,
          number: 7,
          status: 'PARTIALLY_RECEIVED',
          supplier: { id: 301, name: 'ОсОО «Шоро»' },
          expectedDate: '2026-12-03',
          overdueDays: 2,
          ignored: false,
          lines: [{ productId: 101, productName: 'Кефир 1 л', unit: 'PCS', expectedQty: '40.000' }],
        },
      ],
    }
    const template: ReceiptTemplate = {
      orderId: 900,
      number: 7,
      supplier: { id: 301, name: 'ОсОО «Шоро»' },
      lines: [{ productId: 101, productName: 'Кефир 1 л', unit: 'PCS', trackExpiry: false, quantity: '40.000', unitCost: '38.5000' }],
    }
    let body: Record<string, unknown> | null = null
    server.use(
      http.get(`${API}/purchase-orders/expected`, () => HttpResponse.json(expected)),
      http.get(`${API}/purchase-orders/900/receipt-lines`, () => HttpResponse.json(template)),
      http.post(`${API}/purchases`, async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>
        return HttpResponse.json(problem(409, 'PURCHASE_ORDER_NOT_OPEN'), { status: 409 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/purchase-orders?tab=expected')
    const card = await screen.findByTestId('expected-delivery')
    expect(within(card).getByText('просрочено на 2 дн.')).toBeInTheDocument()
    await user.click(within(card).getByRole('link', { name: 'Принять' }))
    expect(await screen.findByText(/Приёмка по заказу № 7/)).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: /Поставщик/ })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Сохранить черновик' }))
    await waitFor(() => expect(body).not.toBeNull())
    expect(body).toMatchObject({ supplierId: 301, purchaseOrderId: 900, lines: [{ productId: 101, quantity: '40', unitCost: '38.5' }] })
  })

  it('AC-CAT-10, AC-SUP-03: product replenishment parameters and pair lead time are saved', async () => {
    const settings: ProductReplenishmentView = {
      productId: 101,
      unit: 'PCS',
      trackExpiry: true,
      shelfLifeDays: 10,
      preferredSupplierId: null,
      safetyDays: null,
      orderMultiple: null,
      minOrderQty: null,
      defaults: { leadTimeDays: 2, orderCycleDays: 7, safetyDays: 2 },
      suppliers: [
        { supplierId: 301, name: 'ОсОО «Шоро»', active: true, leadTimeDays: null, supplierLeadTimeDays: 3, lastPurchasePrice: '38.5000', lastPurchaseAt: '2026-12-04T05:00:00Z' },
      ],
    }
    let body: unknown = null
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product())),
      http.get(`${API}/products/101/replenishment`, () => HttpResponse.json(settings)),
      http.put(`${API}/products/101/replenishment`, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(settings)
      }),
    )
    const user = userEvent.setup()
    renderApp('/catalog/products/101?tab=replenishment')
    const card = await screen.findByTestId('product-replenishment')
    expect(within(card).getByText('у поставщика: 3')).toBeInTheDocument()
    await within(card).findByRole('option', { name: 'ОсОО «Шоро»' })
    await user.selectOptions(within(card).getByLabelText('Предпочтительный поставщик'), '301')
    await user.type(within(card).getByLabelText('Кратность заказа, шт'), '12')
    await user.type(within(card).getByLabelText('Минимальный заказ, шт'), '24')
    await user.type(within(card).getByLabelText('Срок поставки, дн.: ОсОО «Шоро»'), '1')
    await user.click(within(card).getByRole('button', { name: 'Сохранить параметры' }))
    await waitFor(() =>
      expect(body).toEqual({
        preferredSupplierId: 301,
        orderMultiple: '12',
        minOrderQty: '24',
        suppliers: [{ supplierId: 301, leadTimeDays: 1 }],
      }),
    )
  })

  it('FR-174: the owner dashboard shows recommendations and overdue orders', async () => {
    const summary: ReplenishmentSummary = { today: '2026-12-05', recommendations: 5, urgent: 2, expectedToday: 1, overdueOrders: 1 }
    server.use(
      http.get(`${API}/replenishment/summary`, () => HttpResponse.json(summary)),
      http.get(`${API}/dashboard/owner`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/stock/value`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/stock/reconciliation/latest`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/expiry/risk/summary`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
    )
    renderApp('/dashboard')
    const card = await screen.findByTestId('dash-replenishment')
    expect(await within(card).findByText('К заказу: 5')).toBeInTheDocument()
    expect(within(card).getByText('Срочно: 2')).toBeInTheDocument()
    expect(within(card).getByText('Просрочено заказов: 1')).toBeInTheDocument()
  })

  it('BR-100: «Вернуть поставщику» posts a write-off with that reason and marks it with the link', async () => {
    const batch: RiskBatchOwner = {
      batchId: 55,
      batchNumber: 12,
      product: { id: 7, name: 'Йогурт', unit: 'PCS' },
      expiryDate: '2026-12-07',
      daysLeft: 2,
      sellDays: 3,
      qtyOnHand: '10.000',
      expectedSold: '6.000',
      riskQty: '4.000',
      level: 'CRITICAL',
      group: 'CRITICAL',
      blocked: false,
      markedDown: false,
      dailyDemand: '2.0000',
      lowData: false,
      recommendedActions: ['RETURN_TO_SUPPLIER'],
      explanation: { code: 'AT_RISK', params: { dailyDemand: '2.0000', periodDays: '28', sellDays: '3', qtyOnHand: '10.000', expectedSold: '6.000', riskQty: '4.000' } },
      avgCost: '50.0000',
      price: '80.00',
      valueAtCost: '200.00',
      valueAtRetail: '320.00',
    }
    const calls: string[] = []
    server.use(
      http.get(`${API}/expiry/batches`, () => HttpResponse.json({ today: '2026-12-05', thresholds: { t1Days: 3, t2Days: 7, t3Days: 14, windowDays: 28, blockOnExpiryDay: false }, groups: [] })),
      http.get(`${API}/expiry/actions`, () =>
        HttpResponse.json<ExpiryActions>({ today: '2026-12-05', items: [{ batch, availableActions: ['RETURN_TO_SUPPLIER'], done: [] }] }),
      ),
      http.post(`${API}/write-offs`, async ({ request }) => {
        calls.push(`write-off ${JSON.stringify(await request.json())}`)
        return HttpResponse.json({ id: 77 }, { status: 201 })
      }),
      http.post(`${API}/expiry/actions`, async ({ request }) => {
        calls.push(`action ${JSON.stringify(await request.json())}`)
        return HttpResponse.json({}, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/expiry')
    await user.click(await screen.findByRole('tab', { name: 'Центр действий' }))
    await user.click(await screen.findByRole('button', { name: 'Вернуть поставщику' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText(/с причиной «Возврат поставщику»/)).toBeInTheDocument()
    await user.click(within(dialog).getByRole('button', { name: 'Подтвердить' }))
    await waitFor(() =>
      expect(calls).toEqual([
        'write-off {"lines":[{"batchId":55,"quantity":"10.000","reason":"RETURN_TO_SUPPLIER"}]}',
        'action {"batchId":55,"action":"RETURN_TO_SUPPLIER","linkedDocType":"WRITE_OFF","linkedDocId":77}',
      ]),
    )
  })
})
