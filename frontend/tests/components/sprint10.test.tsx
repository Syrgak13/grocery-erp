import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import type {
  AuditLogPage,
  ExpiryLists,
  PurchaseView,
  RecurringExpenseView,
  RiskSummary,
  StaffDashboardResponse,
  SupplierPurchaseHistory,
} from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, purchase, purchaseLine, session, staffList, staffMember } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = me()
const staff = me({ id: 2, login: 'bakyt', fullName: 'Бакыт Асанов', role: 'STAFF', permissions: [] })
const thresholds = { t1Days: 3, t2Days: 7, t3Days: 14, windowDays: 28, blockOnExpiryDay: false }

const staffDashboard: StaffDashboardResponse = {
  businessDate: '2026-12-05',
  expiry: { expired: 2, today: 1, critical: 3, high: 0, medium: 4 },
  lowStock: [
    { productId: 7, name: 'Молоко 1 л', unit: 'PCS', stock: '2.000', urgent: true },
    { productId: 8, name: 'Соль', unit: 'PCS', stock: '0.000', urgent: false },
  ],
  lowStockTotal: 5,
  ownSaleCount: 2,
  ownRevenue: '150.00',
}

const history: SupplierPurchaseHistory = {
  supplierId: 301,
  supplierName: 'Молочный двор',
  from: '2026-12-01',
  to: '2026-12-05',
  purchases: [
    { id: 11, number: 3, businessDate: '2026-12-04', invoiceNumber: 'Н-15', invoiceDate: '2026-12-04', totalAmount: '2000.00', paymentStatus: 'PAID', paidAt: '2026-12-04T08:00:00Z' },
    { id: 10, number: 2, businessDate: '2026-12-02', invoiceNumber: null, invoiceDate: null, totalAmount: '1000.00', paymentStatus: 'UNPAID', paidAt: null },
  ],
  total: '3000.00',
  unpaidTotal: '1500.00',
  unpaidCount: 2,
}

const auditPage1: AuditLogPage = {
  items: [
    {
      id: 90,
      createdAt: '2026-12-05T05:00:00Z',
      userId: 1,
      userName: 'Айгуль Токтосунова',
      eventType: 'PRICE_CHANGED',
      entityType: 'product',
      entityId: 7,
      oldValue: { retailPrice: '80.00' },
      newValue: { retailPrice: '85.00' },
    },
  ],
  nextCursor: 'CURSOR-2',
}

const auditPage2: AuditLogPage = {
  items: [
    {
      id: 80,
      createdAt: '2026-12-04T05:00:00Z',
      userId: null,
      userName: null,
      eventType: 'EXPENSE_CHANGED',
      entityType: 'expense',
      entityId: 3,
      oldValue: null,
      newValue: { amount: '20000.00' },
    },
  ],
  nextCursor: null,
}

const server = setupServer(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))))

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('Панели (Sprint 10)', () => {
  it('AC-DASH-03: STAFF dashboard shows own receipts, expiry counts and low stock, without store money', async () => {
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))),
      http.get(`${API}/dashboard/staff`, () => HttpResponse.json(staffDashboard)),
    )
    renderApp('/dashboard')
    const panel = await screen.findByTestId('dash-staff')
    expect(within(panel).getByTestId('dash-own-revenue')).toHaveTextContent(/150,00/)
    expect(within(panel).getByText('2 чека')).toBeInTheDocument()
    expect(within(panel).getByText('Истёкшие партии: 2')).toHaveAttribute('href', '/expiry?group=EXPIRED')
    expect(within(panel).getByText('Критический срок: 3')).toHaveAttribute('href', '/expiry?group=CRITICAL')
    expect(within(panel).getByText('Мало на остатке: 5')).toBeInTheDocument()
    expect(within(panel).getByRole('link', { name: 'Молоко 1 л' })).toHaveAttribute('href', '/catalog/products/7')
    // Других денежных сумм на панели STAFF нет
    expect(panel.textContent?.match(/сом/g) ?? []).toHaveLength(1)
  })

  it('AC-DASH-04: OWNER expired widget opens the expiry list filtered to expired batches', async () => {
    const summary: RiskSummary = { today: '2026-12-05', levels: [], atRiskValueAtCost: '100.00', expiredBatchCount: 2, todayBatchCount: 0 }
    const lists: ExpiryLists = {
      today: '2026-12-05',
      thresholds,
      groups: [
        { group: 'EXPIRED', batches: [] },
        { group: 'CRITICAL', batches: [] },
      ],
    }
    server.use(
      http.get(`${API}/dashboard/owner`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/stock/value`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/stock/reconciliation/latest`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/replenishment/summary`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/expiry/risk/summary`, () => HttpResponse.json(summary)),
      http.get(`${API}/expiry/batches`, () => HttpResponse.json(lists)),
    )
    const user = userEvent.setup()
    const { router } = renderApp('/dashboard')
    const card = await screen.findByTestId('dash-expiry')
    await user.click(await within(card).findByText('Истёкших партий: 2'))
    await waitFor(() => expect(router.state.location.search).toBe('?group=EXPIRED'))
    expect(await screen.findByTestId('expiry-group-filter')).toHaveTextContent('Показана группа: Истёкшие')
    await user.click(screen.getByRole('button', { name: 'Показать все группы' }))
    await waitFor(() => expect(router.state.location.search).toBe(''))
  })
})

describe('Журнал аудита (FR-212)', () => {
  it('AC-AUD-04: filters by user and event type, expands old and new values, loads more by cursor', async () => {
    const requests: string[] = []
    server.use(
      http.get(`${API}/users`, () => HttpResponse.json(staffList([staffMember({ id: 2, fullName: 'Нурлан Беков' })]))),
      http.get(`${API}/audit-log`, ({ request }) => {
        const url = new URL(request.url)
        requests.push(url.search)
        return HttpResponse.json(url.searchParams.get('cursor') === 'CURSOR-2' ? auditPage2 : auditPage1)
      }),
    )
    const user = userEvent.setup()
    renderApp('/audit-log')
    const [first] = await screen.findAllByTestId('audit-row')
    expect(first).toHaveTextContent('Цена изменена')
    expect(first).toHaveTextContent('Товар № 7')

    await user.click(screen.getByRole('button', { name: 'Подробности' }))
    const details = screen.getByTestId('audit-details')
    expect(within(details).getByText('80.00')).toBeInTheDocument()
    expect(within(details).getByText('85.00')).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Показать ещё' }))
    expect(await screen.findByText('Система')).toBeInTheDocument()
    expect(screen.getAllByTestId('audit-row')).toHaveLength(2)
    expect(screen.queryByRole('button', { name: 'Показать ещё' })).not.toBeInTheDocument()

    await user.selectOptions(screen.getByLabelText('Сотрудник'), 'Нурлан Беков')
    await user.selectOptions(screen.getByLabelText('Событие'), 'Возврат')
    await waitFor(() => expect(requests.at(-1)).toBe('?userId=2&eventType=RETURN_POSTED&size=50'))
  })
})

describe('Поставщики и приёмки (FR-045, FR-046)', () => {
  it('AC-SUP-06/07: supplier history shows purchases, period total and unpaid; marks a purchase paid', async () => {
    const patches: string[] = []
    server.use(
      http.get(`${API}/suppliers/301/purchases`, () => HttpResponse.json(history)),
      http.patch(`${API}/purchases/10/payment-status`, async ({ request }) => {
        patches.push(JSON.stringify(await request.json()))
        return HttpResponse.json(purchase({ id: 10, status: 'POSTED', paymentStatus: 'PAID' }))
      }),
    )
    const user = userEvent.setup()
    renderApp('/suppliers/301')
    expect(await screen.findByRole('heading', { name: 'Закупки у «Молочный двор»' })).toBeInTheDocument()
    expect(screen.getByTestId('supplier-total')).toHaveTextContent(/3\s?000,00/)
    expect(screen.getByTestId('supplier-unpaid')).toHaveTextContent(/1\s?500,00/)
    expect(screen.getByRole('link', { name: 'Приёмка 2' })).toHaveAttribute('href', '/purchases/10')
    const row = screen.getByRole('link', { name: 'Приёмка 2' }).closest('tr')
    if (!row) throw new Error('no row')
    await user.click(within(row).getByRole('button', { name: 'Оплачено' }))
    await waitFor(() => expect(patches).toEqual(['{"status":"PAID"}']))
  })

  it('FR-046: OWNER toggles payment on a posted purchase', async () => {
    let current: PurchaseView = purchase({
      id: 12,
      number: 4,
      status: 'POSTED',
      paymentStatus: 'UNPAID',
      postedAt: '2026-12-05T04:00:00Z',
      businessDate: '2026-12-05',
      totalAmount: '500.00',
      lines: [purchaseLine()],
    })
    server.use(
      http.get(`${API}/purchases/12`, () => HttpResponse.json(current)),
      http.patch(`${API}/purchases/12/payment-status`, async ({ request }) => {
        const body = (await request.json()) as { status: 'PAID' | 'UNPAID' }
        current = { ...current, paymentStatus: body.status }
        return HttpResponse.json(current)
      }),
    )
    const user = userEvent.setup()
    renderApp('/purchases/12')
    expect(await screen.findByTestId('purchase-payment')).toHaveTextContent('Не оплачено')
    await user.click(screen.getByRole('button', { name: 'Отметить оплаченной' }))
    await waitFor(() => expect(screen.getByTestId('purchase-payment')).toHaveTextContent('Оплачено'))
    expect(screen.getByRole('button', { name: 'Снять отметку об оплате' })).toBeInTheDocument()
  })
})

describe('Регулярные расходы (FR-166)', () => {
  it('AC-EXPN-06: OWNER creates a rent template for the 1st day of month', async () => {
    const created: unknown[] = []
    let templates: RecurringExpenseView[] = []
    server.use(
      http.get(`${API}/expense-categories`, () =>
        HttpResponse.json([{ id: 1, name: 'Аренда', system: true, active: true, version: 0 }]),
      ),
      http.get(`${API}/expenses`, () =>
        HttpResponse.json({ from: '2026-12-01', to: '2026-12-05', items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, total: '0.00', byCategory: [] }),
      ),
      http.get(`${API}/recurring-expenses`, () => HttpResponse.json(templates)),
      http.post(`${API}/recurring-expenses`, async ({ request }) => {
        const body = await request.json()
        created.push(body)
        const view: RecurringExpenseView = {
          id: 5, categoryId: 1, categoryName: 'Аренда', amount: '20000.00', paymentMethod: 'TRANSFER', dayOfMonth: 1,
          comment: null, active: true, lastGeneratedFor: '2026-12-01', version: 0,
        }
        templates = [view]
        return HttpResponse.json(view, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/expenses')
    const card = await screen.findByTestId('recurring-expenses')
    expect(await within(card).findByText('Шаблонов нет. Например: аренда 1-го числа.')).toBeInTheDocument()
    await user.click(within(card).getByRole('button', { name: 'Добавить шаблон' }))
    const dialog = await screen.findByRole('dialog')
    await user.selectOptions(within(dialog).getByLabelText('Категория'), 'Аренда')
    await user.type(within(dialog).getByLabelText('Сумма, сом'), '20000')
    await user.selectOptions(within(dialog).getByLabelText('Способ оплаты'), 'Перевод')
    await user.click(within(dialog).getByRole('button', { name: 'Сохранить' }))
    await waitFor(() =>
      expect(created).toEqual([{ categoryId: 1, amount: '20000', paymentMethod: 'TRANSFER', dayOfMonth: 1, active: true }]),
    )
    expect(await within(card).findByText(/Аренда: 20\s?000,00 сом, 1-го числа/)).toBeInTheDocument()
  })
})
