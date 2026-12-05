import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import type {
  ExpiryActionDone,
  ExpiryActionRequest,
  ExpiryActions,
  ExpiryLists,
  RiskBatchOwner,
  RiskBatchStaff,
  RiskResponse,
  RiskSummary,
} from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const thresholds = { t1Days: 3, t2Days: 7, t3Days: 14, windowDays: 28, blockOnExpiryDay: false }

function staffBatch(overrides: Partial<RiskBatchStaff> = {}): RiskBatchStaff {
  return {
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
    recommendedActions: ['MARKDOWN', 'MOVE_FRONT', 'RETURN_TO_SUPPLIER'],
    explanation: {
      code: 'AT_RISK',
      params: {
        dailyDemand: '2.0000',
        periodDays: '28',
        netSold: '56.000',
        lowData: 'false',
        daysLeft: '2',
        sellDays: '3',
        qtyOnHand: '10.000',
        expectedSold: '6.000',
        riskQty: '4.000',
      },
    },
    ...overrides,
  }
}

function ownerBatch(overrides: Partial<RiskBatchOwner> = {}): RiskBatchOwner {
  const base = staffBatch()
  return {
    ...base,
    avgCost: '50.0000',
    price: '80.00',
    valueAtCost: '200.00',
    valueAtRetail: '320.00',
    explanation: { code: 'AT_RISK', params: { ...base.explanation.params, avgCost: '50.0000', valueAtCost: '200.00' } },
    ...overrides,
  }
}

const summary: RiskSummary = {
  today: '2026-12-05',
  levels: [],
  atRiskValueAtCost: '1234.50',
  expiredBatchCount: 2,
  todayBatchCount: 1,
}

const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me()))),
  http.get(`${API}/expiry/batches`, () =>
    HttpResponse.json<ExpiryLists>({ today: '2026-12-05', thresholds, groups: [{ group: 'CRITICAL', batches: [ownerBatch()] }] }),
  ),
  http.get(`${API}/expiry/risk`, () => HttpResponse.json<RiskResponse>({ today: '2026-12-05', thresholds, batches: [ownerBatch()] })),
  http.get(`${API}/expiry/risk/summary`, () => HttpResponse.json(summary)),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

const done: ExpiryActionDone = {
  id: 1,
  batchId: 55,
  action: 'MARKDOWN',
  levelAtAction: 'CRITICAL',
  doneAt: '2026-12-05T04:00:00Z',
  doneBy: { id: 1, fullName: 'Айгуль Токтосунова' },
  linkedDocType: null,
  linkedDocId: null,
  comment: null,
}

describe('Сроки годности (Sprint 8)', () => {
  it('AC-EXP-01: lists group batches by the store thresholds', async () => {
    renderApp('/expiry')
    expect(await screen.findByRole('heading', { name: /До 3 дн\. · 1/ })).toBeInTheDocument()
    expect(screen.getByText('Йогурт')).toBeInTheDocument()
    expect(screen.getByText('Критический')).toBeInTheDocument()
  })

  it('AC-RISK-05: OWNER sees the explanation in numbers with the value at cost', async () => {
    const user = userEvent.setup()
    renderApp('/expiry')
    await user.click(await screen.findByRole('tab', { name: 'Риск' }))
    await user.click(await screen.findByRole('button', { name: 'Объяснение' }))
    expect(screen.getByText(/D = 2\.0000 в день за 28 дн\..*продастся 6 шт из 10 шт, под риском 4 шт/)).toBeInTheDocument()
    expect(screen.getByText(/Сумма под риском 200,00/)).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'Сохранено' })).toBeInTheDocument()
  })

  it('AC-EXP-06: STAFF sees no money and can only move the batch forward', async () => {
    const posted: ExpiryActionRequest[] = []
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me({ role: 'STAFF' })))),
      http.get(`${API}/expiry/actions`, () =>
        HttpResponse.json<ExpiryActions>({
          today: '2026-12-05',
          items: [{ batch: staffBatch({ recommendedActions: ['MOVE_FRONT'] }), availableActions: ['MOVE_FRONT'], done: [] }],
        }),
      ),
      http.post(`${API}/expiry/actions`, async ({ request }) => {
        posted.push((await request.json()) as ExpiryActionRequest)
        return HttpResponse.json({ ...done, action: 'MOVE_FRONT' }, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/expiry')
    await user.click(await screen.findByRole('tab', { name: 'Центр действий' }))
    const item = await screen.findByTestId('expiry-action-item')
    expect(within(item).queryByText(/Сумма под риском/)).not.toBeInTheDocument()
    expect(screen.queryByRole('tab', { name: 'Сохранено' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Пересчитать' })).not.toBeInTheDocument()
    expect(within(item).queryByRole('button', { name: 'Уценить' })).not.toBeInTheDocument()
    await user.click(within(item).getByRole('button', { name: 'Выложить вперёд' }))
    await waitFor(() => expect(posted).toEqual([{ batchId: 55, action: 'MOVE_FRONT' }]))
  })

  it('AC-EXP-04: markdown from the action center sets the price, then marks the action done', async () => {
    const calls: string[] = []
    let marked = false
    server.use(
      http.get(`${API}/expiry/actions`, () =>
        HttpResponse.json<ExpiryActions>({
          today: '2026-12-05',
          items: [
            {
              batch: ownerBatch({ markedDown: marked }),
              availableActions: ['MARKDOWN', 'MOVE_FRONT', 'RETURN_TO_SUPPLIER'],
              done: marked ? [done] : [],
            },
          ],
        }),
      ),
      http.put(`${API}/batches/55/markdown`, async ({ request }) => {
        calls.push(`markdown ${JSON.stringify(await request.json())}`)
        return HttpResponse.json({})
      }),
      http.post(`${API}/expiry/actions`, async ({ request }) => {
        calls.push(`action ${JSON.stringify(await request.json())}`)
        marked = true
        return HttpResponse.json(done, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/expiry')
    await user.click(await screen.findByRole('tab', { name: 'Центр действий' }))
    await user.click(await screen.findByRole('button', { name: 'Уценить' }))
    const dialog = await screen.findByRole('dialog')
    await user.type(within(dialog).getByLabelText('Цена уценки, сом'), '55,5')
    await user.click(within(dialog).getByRole('button', { name: 'Подтвердить' }))
    await waitFor(() =>
      expect(calls).toEqual(['markdown {"price":"55.5"}', 'action {"batchId":55,"action":"MARKDOWN"}']),
    )
    expect(await screen.findByText(/Выполнено: Уценить — Айгуль Токтосунова/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Уценить' })).toBeDisabled()
  })

  it('shows the server limit when recalculation is repeated within a minute', async () => {
    server.use(http.post(`${API}/expiry/recalculate`, () => HttpResponse.json(problem(429, 'RATE_LIMITED', { params: { retryAfterSeconds: 42 } }), { status: 429 })))
    const user = userEvent.setup()
    renderApp('/expiry')
    await user.click(await screen.findByRole('button', { name: 'Пересчитать' }))
    expect(await screen.findByText('Слишком много запросов, повторите через 42 с.')).toBeInTheDocument()
  })

  it('FR-172: the owner dashboard shows the value at risk and expired batches', async () => {
    server.use(
      http.get(`${API}/dashboard/owner`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/stock/value`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
      http.get(`${API}/stock/reconciliation/latest`, () => HttpResponse.json(problem(500, 'INTERNAL'), { status: 500 })),
    )
    renderApp('/dashboard')
    const card = await screen.findByTestId('dash-expiry')
    expect(await within(card).findByText(/1\s?234,50/)).toBeInTheDocument()
    expect(within(card).getByText('Истёкших партий: 2')).toBeInTheDocument()
  })
})
