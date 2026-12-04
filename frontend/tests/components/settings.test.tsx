import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import type { StoreOwnerView } from '@/shared/api/types'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const ownerView: StoreOwnerView = {
  id: 10,
  name: 'Магазин «Береке»',
  address: 'Токмок, ул. Ленина 1',
  phone: null,
  currency: 'KGS',
  timeZone: 'Asia/Bishkek',
  blockOnExpiryDay: false,
  expiryT1Days: 3,
  expiryT2Days: 7,
  expiryT3Days: 14,
  riskWindowDays: 28,
  staffDiscountLimitPct: '10.00',
  returnWindowDays: 14,
  defaultLeadTimeDays: 2,
  defaultOrderCycleDays: 7,
  defaultSafetyDays: 2,
  overdueOrderIgnoreDays: 14,
  version: 3,
}

const server = setupServer()
beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('P22 settings', () => {
  it('saves with the version the owner saw', async () => {
    let sent: Record<string, unknown> | null = null
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me()))),
      http.get(`${API}/store`, () => HttpResponse.json(ownerView)),
      http.put(`${API}/store`, async ({ request }) => {
        sent = (await request.json()) as Record<string, unknown>
        return HttpResponse.json({ ...ownerView, returnWindowDays: 7, version: 4 })
      }),
    )
    renderApp('/settings')
    const user = userEvent.setup()
    const field = await screen.findByLabelText('Окно возврата, дн.')
    await user.clear(field)
    await user.type(field, '7')
    await user.click(screen.getByRole('button', { name: 'Сохранить' }))
    expect(await screen.findByText('Настройки сохранены')).toBeInTheDocument()
    expect(sent).toMatchObject({ returnWindowDays: 7, version: 3, staffDiscountLimitPct: '10.00', phone: null })
    expect(sent).not.toHaveProperty('currency')
  })

  it('explains a version conflict and offers to reload', async () => {
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me()))),
      http.get(`${API}/store`, () => HttpResponse.json(ownerView)),
      http.put(`${API}/store`, () => HttpResponse.json(problem(409, 'VERSION_CONFLICT'), { status: 409 })),
    )
    renderApp('/settings')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Телефон'), '+996 555 000 000')
    await user.click(screen.getByRole('button', { name: 'Сохранить' }))
    expect(await screen.findByText(/Кто-то изменил настройки раньше вас/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Загрузить актуальные' })).toBeInTheDocument()
  })

  it('shows staff a read-only subset without a save button', async () => {
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me({ role: 'STAFF' })))),
      http.get(`${API}/store`, () =>
        HttpResponse.json({
          id: 10,
          name: 'Магазин «Береке»',
          address: null,
          currency: 'KGS',
          timeZone: 'Asia/Bishkek',
          expiryT1Days: 3,
          expiryT2Days: 7,
          expiryT3Days: 14,
          staffDiscountLimitPct: '10.00',
        }),
      ),
    )
    renderApp('/settings')
    expect(await screen.findByText(/Настройки меняет владелец магазина/)).toBeInTheDocument()
    expect(screen.getByText('10,00')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Сохранить' })).not.toBeInTheDocument()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
  })
})
