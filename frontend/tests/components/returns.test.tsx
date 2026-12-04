import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import Big from 'big.js'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { parseReturnQuantity, previewRefund } from '@/features/returns/returnMath'
import type { CreateReturnRequest, ReturnableSale, ReturnOwnerView } from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = me()

function returnable(overrides: Partial<ReturnableSale> = {}): ReturnableSale {
  return {
    saleId: 501,
    saleNumber: 42,
    saleDate: '2026-12-04',
    postedAt: '2026-12-04T06:00:00Z',
    paymentMethod: 'CARD',
    saleTotal: '160.00',
    windowDays: 14,
    lastReturnDay: '2026-12-18',
    windowExpired: false,
    lines: [
      {
        saleItemId: 9001,
        lineNo: 1,
        productId: 7,
        productName: 'Чай',
        unit: 'PCS',
        soldQty: '3.000',
        returnedQty: '1.000',
        returnableQty: '2.000',
        saleableLimit: '2.000',
        lineTotal: '100.00',
        returnedAmount: '33.33',
      },
      {
        saleItemId: 9002,
        lineNo: 2,
        productId: 8,
        productName: 'Молоко',
        unit: 'PCS',
        soldQty: '1.000',
        returnedQty: '0.000',
        returnableQty: '1.000',
        saleableLimit: '0.000',
        lineTotal: '60.00',
        returnedAmount: '0.00',
      },
    ],
    previousReturns: [{ id: 70, number: 3, businessDate: '2026-12-04', refundAmount: '33.33' }],
    ...overrides,
  }
}

const posted: ReturnOwnerView = {
  id: 71,
  number: 4,
  saleId: 501,
  saleNumber: 42,
  saleDate: '2026-12-04',
  postedAt: '2026-12-04T07:00:00Z',
  businessDate: '2026-12-04',
  postedBy: { id: 1, fullName: 'Айгуль Токтосунова' },
  refundMethod: 'CARD',
  refundAmount: '66.67',
  reasonComment: null,
  damagedWriteOff: { id: 300, number: 9 },
  lines: [
    {
      lineNo: 1,
      saleItemId: 9001,
      productId: 7,
      productName: 'Чай',
      unit: 'PCS',
      quantity: '2.000',
      condition: 'SALEABLE',
      forcedDamaged: false,
      refundAmount: '66.67',
      parts: [{ batchId: 5, batchNumber: 12, quantity: '2.000', damaged: false }],
      unitCost: '20.0000',
      costAmount: '40.00',
    },
  ],
  costAmount: '40.00',
}

const server = setupServer(
  http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(owner))),
  http.get(`${API}/sales/501/returnable`, () => HttpResponse.json(returnable())),
  http.get(`${API}/returns/71`, () => HttpResponse.json(posted)),
  http.get(`${API}/returns`, () => HttpResponse.json({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('Return money preview (BR-093)', () => {
  it('AC-RET-02: 33.33, 33.33 and the closing return takes 33.34', () => {
    expect(previewRefund('100.00', '0.00', '3.000', '0.000', new Big(1)).toFixed(2)).toBe('33.33')
    expect(previewRefund('100.00', '33.33', '3.000', '1.000', new Big(1)).toFixed(2)).toBe('33.33')
    expect(previewRefund('100.00', '66.66', '3.000', '2.000', new Big(1)).toFixed(2)).toBe('33.34')
  })

  it('quantity follows the unit: whole pieces, up to 3 decimals by weight', () => {
    expect(parseReturnQuantity('2', 'PCS')?.toString()).toBe('2')
    expect(parseReturnQuantity('1,5', 'PCS')).toBeNull()
    expect(parseReturnQuantity('1,25', 'KG')?.toString()).toBe('1.25')
    expect(parseReturnQuantity('0', 'KG')).toBeNull()
  })
})

describe('Return screen (P15)', () => {
  it('FR-111–FR-117: closes the line with the remaining kopecks and sends one request with a key', async () => {
    let sent: CreateReturnRequest | null = null
    let key: string | null = null
    server.use(
      http.post(`${API}/returns`, async ({ request }) => {
        sent = (await request.json()) as CreateReturnRequest
        key = request.headers.get('Idempotency-Key')
        return HttpResponse.json(posted, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderApp('/returns/new?saleId=501')
    expect(await screen.findByRole('heading', { name: 'Возврат по чеку № 42' })).toBeInTheDocument()
    expect(screen.getByText(/№ 3 от/)).toBeInTheDocument()
    // Молоко из истёкшей партии: только брак, с объяснением (FR-117)
    expect(screen.getByText('Партия истекла — товар будет списан как брак')).toBeInTheDocument()

    await user.click(screen.getByRole('checkbox', { name: 'Чай' }))
    // Оставшиеся 2 из 3: 100,00 − 33,33 = 66,67
    expect(screen.getByTestId('return-total')).toHaveTextContent(/66,67/)
    const quantity = screen.getByRole('textbox', { name: 'Количество: Чай' })
    await user.clear(quantity)
    await user.type(quantity, '3')
    expect(screen.getByText(/Не больше 2/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Оформить возврат' })).toBeDisabled()
    await user.clear(quantity)
    await user.type(quantity, '2')
    await user.click(screen.getByRole('button', { name: 'Оформить возврат' }))

    expect(await screen.findByRole('heading', { name: 'Возврат № 4' })).toBeInTheDocument()
    expect(sent).toEqual({ saleId: 501, lines: [{ saleItemId: 9001, quantity: '2', condition: 'SALEABLE' }] })
    expect(key).toMatch(/^[0-9a-f-]{36}$/)
    expect(screen.getByText('Брак списан документом № 9')).toBeInTheDocument()
    // Себестоимость видит только владелец
    expect(screen.getByText('Себестоимость возврата')).toBeInTheDocument()
  })

  it('shows the server reason when the quantity was taken by a parallel return', async () => {
    server.use(
      http.post(`${API}/returns`, () =>
        HttpResponse.json(problem(422, 'RETURN_QTY_EXCEEDED', { params: { available: '1' } }), { status: 422 }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/returns/new?saleId=501')
    await user.click(await screen.findByRole('checkbox', { name: 'Чай' }))
    await user.click(screen.getByRole('button', { name: 'Оформить возврат' }))
    expect(await screen.findByText(/по строке доступно не больше 1/)).toBeInTheDocument()
  })

  it('AC-RET-05: an expired window shows the last day and no form', async () => {
    server.use(
      http.get(`${API}/sales/501/returnable`, () =>
        HttpResponse.json(returnable({ windowExpired: true, lastReturnDay: '2026-11-20' })),
      ),
    )
    renderApp('/returns/new?saleId=501')
    expect(await screen.findByText(/Срок возврата \(14 дн\.\) истёк 20\.11\.2026/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Оформить возврат' })).not.toBeInTheDocument()
  })

  it('AC-RET-06: staff sees that older receipts are returned by the owner', async () => {
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me({ role: 'STAFF' })))),
      http.get(`${API}/sales/501/returnable`, () =>
        HttpResponse.json(problem(403, 'RETURN_REQUIRES_OWNER'), { status: 403 }),
      ),
    )
    renderApp('/returns/new?saleId=501')
    expect(await screen.findByText('Возвраты по чекам прошлых дней оформляет владелец магазина.')).toBeInTheDocument()
  })

  it('finds a receipt by number and opens the return form', async () => {
    server.use(
      http.get(`${API}/sales/returnable`, ({ request }) =>
        new URL(request.url).searchParams.get('number') === '42'
          ? HttpResponse.json(returnable())
          : HttpResponse.json(problem(404, 'NOT_FOUND'), { status: 404 }),
      ),
    )
    const user = userEvent.setup()
    renderApp('/returns')
    expect(await screen.findByText('Возвратов пока не было')).toBeInTheDocument()
    const number = screen.getByRole('textbox', { name: 'Номер чека' })
    await user.type(number, '41')
    await user.click(screen.getByRole('button', { name: 'Найти' }))
    expect(await screen.findByText('Чек № 41 не найден. Проверьте номер.')).toBeInTheDocument()
    await user.clear(number)
    await user.type(number, '42')
    await user.click(screen.getByRole('button', { name: 'Найти' }))
    expect(await screen.findByRole('heading', { name: 'Возврат по чеку № 42' })).toBeInTheDocument()
  })

  it('prints a non-fiscal return receipt', async () => {
    const user = userEvent.setup()
    renderApp('/returns/71')
    await user.click(await screen.findByRole('button', { name: 'Квитанция' }))
    const receipt = document.getElementById('print-receipt')
    expect(receipt).not.toBeNull()
    expect(within(receipt as HTMLElement).getAllByText('Не является фискальным документом')).toHaveLength(2)
    await waitFor(() => expect(within(receipt as HTMLElement).getByText(/По чеку № 42/)).toBeInTheDocument())
  })
})
