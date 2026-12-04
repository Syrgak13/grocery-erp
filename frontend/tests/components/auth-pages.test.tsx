import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session, staffList } from '../support/fixtures'
import { renderApp } from '../support/renderApp'

const anonymous = http.post(`${API}/auth/refresh`, () => HttpResponse.json(problem(401, 'AUTH_REFRESH_INVALID'), { status: 401 }))
const server = setupServer(anonymous)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => {
  server.resetHandlers()
  setAccessToken(null)
})
afterAll(() => server.close())

async function submitLogin(login = 'owner', password = 'Kassa-Tokmok-2026') {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('Логин'), login)
  await user.type(screen.getByLabelText('Пароль'), password)
  await user.click(screen.getByRole('button', { name: 'Войти' }))
}

describe('P01 login', () => {
  it('requires login and password before calling the server', async () => {
    renderApp('/login')
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Войти' }))
    expect(await screen.findAllByText('Обязательное поле')).toHaveLength(2)
  })

  it('shows one message for a wrong login or password (no account enumeration)', async () => {
    server.use(http.post(`${API}/auth/login`, () => HttpResponse.json(problem(401, 'AUTH_INVALID_CREDENTIALS'), { status: 401 })))
    renderApp('/login')
    await submitLogin()
    expect(await screen.findByRole('alert')).toHaveTextContent('Неверный логин или пароль.')
    expect(screen.getByLabelText('Пароль')).toHaveValue('')
  })

  it('shows until when the login is locked, in store time', async () => {
    server.use(
      http.post(`${API}/auth/login`, () =>
        HttpResponse.json(problem(423, 'AUTH_LOCKED', { params: { lockedUntil: '2026-12-02T08:45:00Z' } }), { status: 423 }),
      ),
    )
    renderApp('/login')
    await submitLogin()
    expect(await screen.findByRole('alert')).toHaveTextContent('Вход заблокирован до 14:45.')
  })

  it('shows the rate limit wait time', async () => {
    server.use(
      http.post(`${API}/auth/login`, () =>
        HttpResponse.json(problem(429, 'RATE_LIMITED', { params: { retryAfterSeconds: 42 } }), { status: 429 }),
      ),
    )
    renderApp('/login')
    await submitLogin()
    expect(await screen.findByRole('alert')).toHaveTextContent('повторите через 42 с')
  })

  it('opens the owner dashboard after login', async () => {
    server.use(http.post(`${API}/auth/login`, () => HttpResponse.json(session(me({ role: 'OWNER' })))))
    const { router } = renderApp('/login')
    await submitLogin()
    await waitFor(() => expect(router.state.location.pathname).toBe('/dashboard'))
    expect(await screen.findByRole('heading', { name: 'Начало работы' })).toBeInTheDocument()
  })

  it('opens the till for staff after login', async () => {
    server.use(http.post(`${API}/auth/login`, () => HttpResponse.json(session(me({ role: 'STAFF', login: 'bakyt' })))))
    const { router } = renderApp('/login')
    await submitLogin('bakyt')
    await waitFor(() => expect(router.state.location.pathname).toBe('/pos'))
  })

  it('returns to ?next= after login, but never to another site', async () => {
    server.use(http.post(`${API}/auth/login`, () => HttpResponse.json(session())))
    const { router } = renderApp('/login?next=%2F%2Fevil.example%2Fsteal')
    await submitLogin()
    await waitFor(() => expect(router.state.location.pathname).toBe('/dashboard'))
  })

  it('forces a password change after logging in with a temporary password (FR-008)', async () => {
    server.use(http.post(`${API}/auth/login`, () => HttpResponse.json(session(me({ role: 'STAFF', mustChangePassword: true })))))
    const { router } = renderApp('/login?next=%2Fsettings')
    await submitLogin()
    await waitFor(() => expect(router.state.location.pathname).toBe('/change-password'))
    expect(await screen.findByRole('heading', { name: 'Смените временный пароль' })).toBeInTheDocument()
  })
})

describe('session restore and guards', () => {
  it('restores the session silently on page load', async () => {
    server.use(http.post(`${API}/auth/refresh`, () => HttpResponse.json(session())))
    const { router } = renderApp('/')
    await waitFor(() => expect(router.state.location.pathname).toBe('/dashboard'))
    expect(screen.getByText('Магазин «Береке»')).toBeInTheDocument()
    expect(screen.getByText('Бизнес-дата: 02.12.2026')).toBeInTheDocument()
  })

  it('shows 403 without loading data when staff opens the staff section directly', async () => {
    let listRequested = false
    server.use(
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(session(me({ role: 'STAFF' })))),
      http.get(`${API}/users`, () => {
        listRequested = true
        return HttpResponse.json(staffList([]))
      }),
    )
    renderApp('/staff')
    expect(await screen.findByRole('heading', { name: 'Нет доступа к этому разделу' })).toBeInTheDocument()
    expect(listRequested).toBe(false)
    expect(screen.queryByRole('link', { name: 'Сотрудники' })).not.toBeInTheDocument()
  })
})

describe('P01a registration', () => {
  it('shows a taken login next to the login field', async () => {
    server.use(
      http.post(`${API}/stores/register`, () =>
        HttpResponse.json(problem(409, 'USERNAME_TAKEN', { errors: [{ field: 'login', code: 'USERNAME_TAKEN' }] }), { status: 409 }),
      ),
    )
    renderApp('/register')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Название магазина'), 'Береке')
    await user.type(screen.getByLabelText('Ваше имя'), 'Айгуль')
    await user.type(screen.getByLabelText('Логин'), 'aigul')
    await user.type(screen.getByLabelText('Пароль'), 'Kassa-Tokmok-2026')
    await user.type(screen.getByLabelText('Повтор пароля'), 'Kassa-Tokmok-2026')
    await user.click(screen.getByRole('checkbox'))
    await user.click(screen.getByRole('button', { name: 'Зарегистрировать' }))
    expect(await screen.findByText('Логин занят. Выберите другой.')).toBeInTheDocument()
    expect(screen.getByLabelText('Логин')).toHaveAttribute('aria-invalid', 'true')
  })

  it('checks that the passwords match before sending', async () => {
    renderApp('/register')
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Пароль'), 'Kassa-Tokmok-2026')
    await user.type(screen.getByLabelText('Повтор пароля'), 'Kassa-Tokmok-2027')
    await user.click(screen.getByRole('button', { name: 'Зарегистрировать' }))
    expect(await screen.findByText('Пароли не совпадают')).toBeInTheDocument()
  })
})
