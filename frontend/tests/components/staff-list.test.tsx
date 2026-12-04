import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session, staffList, staffMember } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const owner = staffMember({ id: 1, fullName: 'Айгуль Токтосунова', login: 'owner', role: 'OWNER', lastLoginAt: '2026-12-02T03:00:00Z' })
const server = setupServer(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me()))))

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

describe('P21 staff', () => {
  it('AC-STORE-09: shows last login in store time, or a dash when the employee never logged in', async () => {
    server.use(
      http.get(`${API}/users`, () =>
        HttpResponse.json(staffList([owner, staffMember(), staffMember({ id: 3, login: 'nurlan', fullName: 'Нурлан', lastLoginAt: null })])),
      ),
    )
    renderApp('/staff')
    const table = await screen.findByRole('table')
    const bakyt = within(table).getByRole('row', { name: /bakyt/ })
    expect(bakyt).toHaveTextContent('26.11.2026 08:15')
    const nurlan = within(table).getByRole('row', { name: /nurlan/ })
    expect(nurlan).toHaveTextContent('—')
    expect(screen.getByText('3 из 10 учётных записей')).toBeInTheDocument()
  })

  it('shows the empty state when the owner works alone', async () => {
    server.use(http.get(`${API}/users`, () => HttpResponse.json(staffList([owner]))))
    renderApp('/staff')
    expect(await screen.findByText(/Вы пока работаете один/)).toBeInTheDocument()
  })

  it('disables adding when the account limit is reached', async () => {
    const items = [owner, ...Array.from({ length: 9 }, (_, i) => staffMember({ id: i + 2, login: `user${i}` }))]
    server.use(http.get(`${API}/users`, () => HttpResponse.json(staffList(items))))
    renderApp('/staff')
    expect(await screen.findByText('В магазине уже 10 учётных записей. Отключите неиспользуемые.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Добавить сотрудника' })).toBeDisabled()
  })

  it('creates an employee and shows the handover screen with the temporary password once', async () => {
    let sent: unknown = null
    server.use(
      http.get(`${API}/users`, () => HttpResponse.json(staffList([owner]))),
      http.post(`${API}/users`, async ({ request }) => {
        sent = await request.json()
        return HttpResponse.json(staffMember({ login: 'bakyt', mustChangePassword: true, lastLoginAt: null }), { status: 201 })
      }),
    )
    renderApp('/staff')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Добавить сотрудника' }))
    const sheet = await screen.findByRole('dialog')
    await user.type(within(sheet).getByLabelText('Имя'), 'Бакыт Асанов')
    await user.type(within(sheet).getByLabelText('Логин'), 'Bakyt')
    await user.click(within(sheet).getByRole('button', { name: 'Сгенерировать' }))
    const password = (within(sheet).getByLabelText('Временный пароль') as HTMLInputElement).value
    expect(password).toMatch(/^[a-km-zA-HJ-NP-Z2-9]{12}$/)
    await user.click(within(sheet).getByRole('button', { name: 'Создать' }))

    const handover = await screen.findByRole('dialog', { name: 'Передайте сотруднику' })
    expect(handover).toHaveTextContent('bakyt')
    expect(handover).toHaveTextContent(password)
    expect(sent).toEqual({ fullName: 'Бакыт Асанов', login: 'bakyt', temporaryPassword: password })
  })

  it('shows a taken login on the login field of the create form', async () => {
    server.use(
      http.get(`${API}/users`, () => HttpResponse.json(staffList([owner]))),
      http.post(`${API}/users`, () =>
        HttpResponse.json(problem(409, 'USERNAME_TAKEN', { errors: [{ field: 'login', code: 'USERNAME_TAKEN' }] }), { status: 409 }),
      ),
    )
    renderApp('/staff')
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Добавить сотрудника' }))
    const sheet = await screen.findByRole('dialog')
    await user.type(within(sheet).getByLabelText('Имя'), 'Бакыт')
    await user.type(within(sheet).getByLabelText('Логин'), 'owner')
    await user.type(within(sheet).getByLabelText('Временный пароль'), 'Vremennyi-77')
    await user.click(within(sheet).getByRole('button', { name: 'Создать' }))
    expect(await within(sheet).findByText('Логин занят. Выберите другой.')).toBeInTheDocument()
  })

  it('grants a permission with one switch and sends the full set', async () => {
    let sent: unknown = null
    server.use(
      http.get(`${API}/users/2`, () => HttpResponse.json(staffMember())),
      http.put(`${API}/users/2/permissions`, async ({ request }) => {
        sent = await request.json()
        return HttpResponse.json(staffMember({ permissions: ['stock.count'] }))
      }),
    )
    renderApp('/staff/2')
    const user = userEvent.setup()
    const toggle = await screen.findByRole('switch', { name: /Инвентаризация/ })
    expect(toggle).not.toBeChecked()
    await user.click(toggle)
    expect(await screen.findByRole('switch', { name: /Инвентаризация/, checked: true })).toBeInTheDocument()
    expect(sent).toEqual({ permissions: ['stock.count'] })
  })
})
