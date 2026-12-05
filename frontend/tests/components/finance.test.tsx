import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import type {
  ExpenseCategoryView,
  ExpenseListResponse,
  ExpenseRequest,
  OwnerDashboardResponse,
  PnlResponse,
  SalesReportResponse,
  SalesReportRow,
} from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const DISCLAIMER = 'Управленческий отчёт. Не является бухгалтерской или налоговой отчётностью'
const owner = me()

const categories: ExpenseCategoryView[] = [
  { id: 1, name: 'Аренда', system: true, active: true, version: 0 },
  { id: 2, name: 'Зарплата', system: true, active: true, version: 0 },
  { id: 7, name: 'Охрана', system: false, active: true, version: 0 },
]

const expenses: ExpenseListResponse = {
  from: '2026-12-01',
  to: '2026-12-04',
  items: [
    {
      id: 11,
      expenseDate: '2026-12-01',
      categoryId: 1,
      categoryName: 'Аренда',
      amount: '5000.00',
      paymentMethod: 'TRANSFER',
      comment: 'Декабрь',
      recurringExpenseId: null,
      version: 0,
    },
  ],
  page: 0,
  size: 20,
  totalItems: 1,
  totalPages: 1,
  total: '8000.00',
  byCategory: [
    { categoryId: 1, name: 'Аренда', amount: '5000.00' },
    { categoryId: 2, name: 'Зарплата', amount: '3000.00' },
  ],
}

function row(overrides: Partial<SalesReportRow> = {}): SalesReportRow {
  return {
    key: '2026-12-04',
    label: null,
    unit: null,
    saleCount: 10,
    quantity: null,
    grossSales: '920.00',
    markdown: '0.00',
    lineDiscounts: '13.00',
    receiptDiscounts: '15.00',
    discounts: '28.00',
    salesRevenue: '892.00',
    returns: '0.00',
    netRevenue: '892.00',
    averageCheck: '89.20',
    costOfSales: '580.12',
    returnCount: 0,
    returnedDiscounts: '0.00',
    netDiscounts: '28.00',
    grossProfit: '311.88',
    grossMarginPct: '34.96',
    ...overrides,
  }
}

const salesReport: SalesReportResponse = {
  from: '2026-12-01',
  to: '2026-12-04',
  groupBy: 'DAY',
  rows: [row()],
  totals: row({ key: '' }),
  disclaimer: DISCLAIMER,
}

const pnl: PnlResponse = {
  from: '2026-12-01',
  to: '2026-12-04',
  grossSales: '920.00',
  discounts: '28.00',
  salesRevenue: '892.00',
  returns: '0.00',
  netRevenue: '892.00',
  costOfSales: '580.12',
  grossProfit: '311.88',
  grossMarginPct: '34.96',
  losses: { writeOffs: '40.00', stockCountNet: '20.00', total: '60.00' },
  expenses: { total: '100.00', byCategory: [{ categoryId: 1, name: 'Аренда', amount: '100.00' }] },
  operatingProfit: '151.88',
  disclaimer: DISCLAIMER,
}

const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))),
  http.get(`${API}/expense-categories`, () => HttpResponse.json(categories)),
  http.get(`${API}/expenses`, () => HttpResponse.json(expenses)),
  http.get(`${API}/recurring-expenses`, () => HttpResponse.json([])),
  http.get(`${API}/reports/sales`, () => HttpResponse.json(salesReport)),
  http.get(`${API}/reports/pnl`, () => HttpResponse.json(pnl)),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('Expenses', () => {
  it('FR-164: shows the period total and totals by category', async () => {
    renderApp('/expenses')
    expect(await screen.findByTestId('expenses-total')).toHaveTextContent(/8\s000,00/)
    const byCategory = screen.getByRole('list', { name: 'Итоги по категориям' })
    expect(within(byCategory).getByText('Зарплата')).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /01\.12\.2026 Аренда Перевод Декабрь 5\s000,00/ })).toBeInTheDocument()
  })

  it('AC-EXPN-01: invalid amount is rejected on the client, a valid expense is posted', async () => {
    let sent: ExpenseRequest | undefined
    server.use(
      http.post(`${API}/expenses`, async ({ request }) => {
        sent = (await request.json()) as ExpenseRequest
        return HttpResponse.json({ ...expenses.items[0], id: 12 }, { status: 201 })
      }),
    )
    renderApp('/expenses')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Добавить расход' }))
    const dialog = await screen.findByRole('dialog')
    await user.selectOptions(within(dialog).getByLabelText('Категория'), 'Охрана')
    await user.type(within(dialog).getByLabelText('Сумма, сом'), '0')
    await user.click(within(dialog).getByRole('button', { name: 'Сохранить' }))
    expect(await within(dialog).findByText(/Сумма должна быть числом в допустимых пределах/)).toBeInTheDocument()
    expect(sent).toBeUndefined()

    await user.clear(within(dialog).getByLabelText('Сумма, сом'))
    await user.type(within(dialog).getByLabelText('Сумма, сом'), '1500,5')
    await user.click(within(dialog).getByRole('button', { name: 'Сохранить' }))
    await waitFor(() => expect(sent).toMatchObject({ categoryId: 7, amount: '1500.5', paymentMethod: 'CASH' }))
  })

  it('AC-EXPN-05: standard categories are marked and cannot be archived; the server error is shown', async () => {
    server.use(
      http.delete(`${API}/expense-categories/7`, () =>
        HttpResponse.json(problem(409, 'EXPENSE_CATEGORY_SYSTEM'), {
          status: 409,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
      ),
    )
    renderApp('/expenses')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Категории' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getAllByText('Стандартная')).toHaveLength(2)
    expect(within(dialog).getAllByRole('button', { name: 'В архив' })).toHaveLength(1)
    await user.click(within(dialog).getByRole('button', { name: 'В архив' }))
    expect(await screen.findByText('Стандартную категорию расходов нельзя изменить или удалить.')).toBeInTheDocument()
  })
})

describe('Reports', () => {
  it('FR-151, FR-157: sales report shows the disclaimer, rows and totals', async () => {
    renderApp('/reports')
    expect(await screen.findByText(DISCLAIMER)).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /04\.12\.2026 10 920,00 28,00 892,00 0,00 892,00 89,20/ })).toBeInTheDocument()
    expect(screen.getByTestId('report-totals')).toHaveTextContent(/Итого/)
  })

  it('FR-153: P&L tab shows losses, expenses and operating profit', async () => {
    renderApp('/reports')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('tab', { name: 'P&L' }))
    expect(await screen.findByTestId('pnl-operating-profit')).toHaveTextContent(/151,88/)
    expect(screen.getByRole('row', { name: /Недостачи минус излишки по инвентаризации 20,00/ })).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /Расходы: Аренда 100,00/ })).toBeInTheDocument()
    expect(screen.getByText(DISCLAIMER)).toBeInTheDocument()
  })

  it('FR-155: export downloads CSV with the same period and grouping', async () => {
    let url: URL | undefined
    server.use(
      http.get(`${API}/reports/sales/export`, ({ request }) => {
        url = new URL(request.url)
        return new HttpResponse('﻿' + DISCLAIMER, {
          headers: { 'Content-Type': 'text/csv', 'Content-Disposition': 'attachment; filename="sales_2026-12-01_2026-12-04.csv"' },
        })
      }),
    )
    const createUrl = vi.fn(() => 'blob:report')
    const revokeUrl = vi.fn()
    Object.assign(URL, { createObjectURL: createUrl, revokeObjectURL: revokeUrl })
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined)
    renderApp('/reports')
    const user = userEvent.setup()
    await screen.findByText(DISCLAIMER)
    await user.selectOptions(screen.getByLabelText('Группировка'), 'PRODUCT')
    await user.click(screen.getByRole('button', { name: 'Скачать CSV' }))
    await waitFor(() => expect(click).toHaveBeenCalled())
    expect(url?.searchParams.get('format')).toBe('csv')
    expect(url?.searchParams.get('groupBy')).toBe('PRODUCT')
    expect(createUrl).toHaveBeenCalled()
    click.mockRestore()
  })
})

describe('Owner dashboard sales widgets', () => {
  it('FR-171: today, comparison with the same day last week and month to date', async () => {
    const dashboard: OwnerDashboardResponse = {
      businessDate: '2026-12-04',
      today: {
        from: '2026-12-04',
        to: '2026-12-04',
        saleCount: 10,
        salesRevenue: '892.00',
        averageCheck: '89.20',
        grossProfit: '311.88',
        returnCount: 1,
        returns: '72.00',
        netRevenue: '820.00',
      },
      sameDayLastWeek: {
        from: '2026-11-27',
        to: '2026-11-27',
        saleCount: 8,
        salesRevenue: '800.00',
        averageCheck: '100.00',
        grossProfit: '300.00',
        returnCount: 0,
        returns: '0.00',
        netRevenue: '800.00',
      },
      monthToDate: {
        from: '2026-12-01',
        to: '2026-12-04',
        saleCount: 30,
        salesRevenue: '2500.00',
        averageCheck: '83.33',
        grossProfit: '900.00',
        returnCount: 1,
        returns: '72.00',
        netRevenue: '2428.00',
      },
      monthDays: [{ date: '2026-12-04', saleCount: 10, salesRevenue: '892.00', grossProfit: '311.88', returns: '72.00', netRevenue: '820.00' }],
      disclaimer: DISCLAIMER,
    }
    server.use(
      http.get(`${API}/dashboard/owner`, () => HttpResponse.json(dashboard)),
      http.get(`${API}/stock/value`, () =>
        HttpResponse.json({ totalValue: '0.00', productCount: 0, totalQty: '0.000', asOf: '2026-12-04T05:00:00Z' }),
      ),
      http.get(`${API}/stock/reconciliation/latest`, () => new HttpResponse(null, { status: 204 })),
    )
    renderApp('/dashboard')
    expect(await screen.findByTestId('dash-revenue-today')).toHaveTextContent(/892,00/)
    expect(screen.getByText(/\+12 % к прошлой неделе/)).toBeInTheDocument()
    expect(screen.getByText(/Чеков: 30/)).toBeInTheDocument()
    // FR-118: возвраты дня видны рядом с выручкой
    expect(screen.getByTestId('dash-returns-today')).toHaveTextContent(/72,00.*820,00/)
  })
})
