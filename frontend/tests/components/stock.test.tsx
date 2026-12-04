import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import type { StockCountOwnerLine, StockCountOwnerView, WriteOffOwnerView } from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, batch, me, problem, product, productPage, session } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = me()
const staff = me({ id: 2, login: 'bakyt', role: 'STAFF', permissions: [] })
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/

function writeOff(overrides: Partial<WriteOffOwnerView> = {}): WriteOffOwnerView {
  return {
    id: 901,
    number: 1,
    kind: 'REGULAR',
    status: 'POSTED',
    reversedWriteOffId: null,
    businessDate: '2026-12-04',
    postedAt: '2026-12-04T05:00:00Z',
    reversedAt: null,
    totalCost: '77.00',
    lines: [
      {
        lineNo: 1,
        batchId: 601,
        batchNumber: 7,
        productId: 101,
        productName: 'Кефир 1 л',
        unit: 'PCS',
        quantity: '2.000',
        reason: 'SPOILED',
        comment: null,
        unitCost: '38.5000',
        costAmount: '77.00',
      },
    ],
    ...overrides,
  }
}

function countLine(overrides: Partial<StockCountOwnerLine> = {}): StockCountOwnerLine {
  return {
    productId: 101,
    productName: 'Кефир 1 л',
    unit: 'PCS',
    trackExpiry: true,
    bookQty: '20.000',
    expectedQtyAtEntry: '20.000',
    countedQty: '18.000',
    countedAt: '2026-12-04T05:00:00Z',
    reason: 'SHORTAGE',
    comment: null,
    expiryDate: null,
    qtyAtPosting: null,
    diffQty: null,
    changedDuringCount: false,
    enteredUnitCost: null,
    unitCost: null,
    costAmount: null,
    ...overrides,
  }
}

function stockCount(overrides: Partial<StockCountOwnerView> = {}): StockCountOwnerView {
  return {
    id: 701,
    number: null,
    scopeType: 'LIST',
    categoryId: null,
    status: 'DRAFT',
    businessDate: null,
    createdAt: '2026-12-04T04:00:00Z',
    postedAt: null,
    version: 1,
    lineCount: 1,
    countedCount: 1,
    shortageCost: null,
    surplusCost: null,
    lines: [countLine()],
    ...overrides,
  }
}

const server = setupServer(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))))

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('Write-offs', () => {
  it('FR-121, FR-122: a line is built from a batch and posted once with an Idempotency-Key', async () => {
    const sent: { body?: unknown; key?: string | null } = {}
    server.use(
      http.get(`${API}/products`, () => HttpResponse.json(productPage([product({ qtyOnHand: '20.000', available: '20.000' })]))),
      http.get(`${API}/products/101/batches`, () => HttpResponse.json([batch()])),
      http.post(`${API}/write-offs`, async ({ request }) => {
        sent.key = request.headers.get('Idempotency-Key')
        sent.body = await request.json()
        return HttpResponse.json(writeOff(), { status: 201 })
      }),
      http.get(`${API}/write-offs/901`, () => HttpResponse.json(writeOff())),
    )
    renderApp('/write-offs/new')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Товар'), 'кеф')
    await user.click(await screen.findByRole('button', { name: /Кефир 1 л/ }))
    const batchSelect = await screen.findByLabelText('Партия')
    await within(batchSelect).findByRole('option', { name: /№ 7/ })
    await user.selectOptions(batchSelect, '601')
    await user.type(screen.getByLabelText('Количество'), '2')
    await user.selectOptions(screen.getByLabelText('Причина'), 'SPOILED')
    await user.click(screen.getByRole('button', { name: 'Добавить строку' }))
    await user.click(screen.getByRole('button', { name: 'Провести списание' }))

    expect(await screen.findByText('Списание проведено')).toBeInTheDocument()
    expect(sent.key).toMatch(UUID)
    expect(sent.body).toEqual({ lines: [{ batchId: 601, quantity: '2', reason: 'SPOILED' }] })
  })

  it('FR-127: staff without the write-off permission cannot open the page', async () => {
    server.use(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(staff))))
    renderApp('/write-offs')
    expect(await screen.findByRole('heading', { name: 'Нет доступа к этому разделу' })).toBeInTheDocument()
  })
})

describe('Stock count', () => {
  it('AC-ADJ-04: stock changed during the count is shown, posting again confirms it', async () => {
    const confirms: unknown[] = []
    const posted = stockCount({
      number: 1,
      status: 'POSTED',
      businessDate: '2026-12-04',
      postedAt: '2026-12-04T06:00:00Z',
      shortageCost: '115.50',
      surplusCost: '0.00',
      lines: [countLine({ qtyAtPosting: '21.000', diffQty: '-3.000', changedDuringCount: true, costAmount: '115.50' })],
    })
    let current = stockCount()
    server.use(
      http.get(`${API}/stock-counts/701`, () => HttpResponse.json(current)),
      http.post(`${API}/stock-counts/701/post`, async ({ request }) => {
        const body = (await request.json()) as { confirmChanged?: boolean }
        confirms.push(body.confirmChanged)
        if (!body.confirmChanged) {
          return HttpResponse.json(
            problem(409, 'COUNT_STALE', {
              params: { lines: [{ productId: 101, productName: 'Кефир 1 л', expectedAtEntry: '20.000', current: '21.000', counted: '18.000' }] },
            }),
            { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
          )
        }
        current = posted
        return HttpResponse.json(posted)
      }),
    )
    renderApp('/stock-counts/701')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Провести' }))
    const dialog = await screen.findByRole('alertdialog')
    expect(within(dialog).getByText(/Кефир 1 л: учёт был 20, сейчас 21, факт 18/)).toBeInTheDocument()
    await user.click(within(dialog).getByRole('button', { name: 'Провести с текущим учётом' }))

    expect(await screen.findByText('изменилось во время пересчёта')).toBeInTheDocument()
    expect(confirms).toEqual([false, true])
  })
})

describe('Product import', () => {
  it('AC-CAT-08: row errors are listed and nothing is imported', async () => {
    server.use(
      http.get(`${API}/products`, () => HttpResponse.json(productPage([]))),
      http.post(`${API}/products/import`, () =>
        HttpResponse.json(
          problem(422, 'IMPORT_INVALID', {
            params: {
              errorCount: 2,
              errors: [
                { row: 3, field: 'unit', code: 'VALIDATION_FORMAT' },
                { row: 5, field: 'openingExpiry', code: 'EXPIRY_REQUIRED' },
              ],
            },
          }),
          { status: 422, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    )
    renderApp('/catalog/import')
    const user = userEvent.setup()
    const file = new File(['Название;Единица\nКефир;ящик\n'], 'products.csv', { type: 'text/csv' })
    await user.upload(await screen.findByLabelText('Файл CSV'), file)
    await user.click(screen.getByRole('button', { name: 'Проверить' }))

    expect(await screen.findByText('Ошибок: 2. Ничего не загружено.')).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /3 Единица Неверный формат значения/ })).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /5 Годен до Укажите срок годности/ })).toBeInTheDocument()
  })
})

describe('Owner dashboard', () => {
  it('FR-075, FR-076: stock value and reconciliation issues are shown, a manual run replaces them', async () => {
    server.use(
      http.get(`${API}/stock/value`, () =>
        HttpResponse.json({ totalValue: '12500.00', productCount: 14, totalQty: '320.000', asOf: '2026-12-04T05:00:00Z' }),
      ),
      http.get(`${API}/stock/reconciliation/latest`, () =>
        HttpResponse.json({
          id: 1,
          trigger: 'SCHEDULED',
          startedAt: '2026-12-03T21:00:00Z',
          finishedAt: '2026-12-03T21:00:01Z',
          issueCount: 1,
          issues: [
            {
              kind: 'BATCH_VS_MOVEMENTS',
              productId: 101,
              productName: 'Кефир 1 л',
              batchId: 601,
              batchNumber: 7,
              expected: '20.000',
              actual: '19.000',
              difference: '-1.000',
            },
          ],
        }),
      ),
      http.post(`${API}/stock/reconciliation`, () =>
        HttpResponse.json({
          id: 2,
          trigger: 'MANUAL',
          startedAt: '2026-12-04T05:00:00Z',
          finishedAt: '2026-12-04T05:00:01Z',
          issueCount: 0,
          issues: [],
        }),
      ),
    )
    renderApp('/dashboard')
    expect(await screen.findByText(/12\s500,00/)).toBeInTheDocument()
    expect(await screen.findByText(/Кефир 1 л, партия № 7: по движениям 20.000, в партии 19.000/)).toBeInTheDocument()

    await userEvent.setup().click(screen.getByRole('button', { name: 'Проверить сейчас' }))
    expect(await screen.findByText(/Расхождений нет/)).toBeInTheDocument()
  })
})

describe('Batch block', () => {
  it('FR-063: the owner blocks an active batch from the product card', async () => {
    let blocked: unknown
    server.use(
      http.get(`${API}/products/101`, () => HttpResponse.json(product({ qtyOnHand: '20.000', available: '20.000' }))),
      http.get(`${API}/products/101/batches`, () => HttpResponse.json([batch()])),
      http.post(`${API}/batches/601/block`, async ({ request }) => {
        blocked = await request.json()
        return HttpResponse.json(batch({ status: 'BLOCKED' }))
      }),
    )
    renderApp('/catalog/products/101?tab=batches')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Заблокировать' }))
    const dialog = await screen.findByRole('alertdialog')
    await user.type(within(dialog).getByLabelText('Причина'), 'Вздутые упаковки')
    await user.click(within(dialog).getByRole('button', { name: 'Заблокировать' }))

    expect(await screen.findByText('Партия заблокирована')).toBeInTheDocument()
    expect(blocked).toEqual({ reason: 'Вздутые упаковки' })
  })
})
