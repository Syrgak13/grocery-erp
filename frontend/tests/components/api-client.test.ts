import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import { isProblem, problemText } from '@/shared/api/problem'
import { refreshSession } from '@/shared/api/refresh'
import { getAccessToken, onSessionEnded, setAccessToken } from '@/shared/auth/tokenStore'
import { API, me, problem, session } from '../support/fixtures'

const server = setupServer()

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
beforeEach(() => setAccessToken(null))
afterEach(() => server.resetHandlers())
afterAll(() => server.close())

describe('api client', () => {
  it('sends X-Requested-With and turns a problem response into Russian text', async () => {
    server.use(
      http.post(`${API}/auth/login`, ({ request }) =>
        HttpResponse.json(
          problem(401, 'AUTH_INVALID_CREDENTIALS', {
            requestId: request.headers.get('X-Requested-With') === 'grocery-erp' ? 'ok' : 'missing-header',
          }),
          { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    )
    const result = await api.POST('/api/v1/auth/login', { body: { login: 'owner', password: 'wrong-password' } })
    const error: unknown = result.error
    expect(result.response.status).toBe(401)
    expect(isProblem(error)).toBe(true)
    if (isProblem(error)) {
      expect(error.requestId).toBe('ok')
      expect(problemText(error)).toBe('Неверный логин или пароль.')
    }
  })

  it('adds the bearer token, and on 401 refreshes once and repeats the request', async () => {
    setAccessToken('expired')
    let refreshCalls = 0
    server.use(
      http.get(`${API}/auth/me`, ({ request }) =>
        request.headers.get('Authorization') === 'Bearer fresh'
          ? HttpResponse.json(me())
          : HttpResponse.json(problem(401, 'UNAUTHENTICATED'), { status: 401 }),
      ),
      http.post(`${API}/auth/refresh`, () => {
        refreshCalls++
        return HttpResponse.json(session(me(), 'fresh'))
      }),
    )
    const profile = await call<{ login: string }>(api.GET('/api/v1/auth/me'))
    expect(profile.login).toBe('owner')
    expect(refreshCalls).toBe(1)
    expect(getAccessToken()).toBe('fresh')
  })

  it('ends the session when the refresh token is no longer valid', async () => {
    setAccessToken('expired')
    const ended = vi.fn()
    const unsubscribe = onSessionEnded(ended)
    server.use(
      http.get(`${API}/auth/me`, () => HttpResponse.json(problem(401, 'UNAUTHENTICATED'), { status: 401 })),
      http.post(`${API}/auth/refresh`, () => HttpResponse.json(problem(401, 'AUTH_REFRESH_REUSED'), { status: 401 })),
    )
    await expect(call(api.GET('/api/v1/auth/me'))).rejects.toMatchObject({ problem: { code: 'UNAUTHENTICATED' } })
    expect(ended).toHaveBeenCalledOnce()
    expect(getAccessToken()).toBeNull()
    unsubscribe()
  })

  it('does not retry a failed login through refresh', async () => {
    let refreshCalls = 0
    server.use(
      http.post(`${API}/auth/login`, () => HttpResponse.json(problem(401, 'AUTH_INVALID_CREDENTIALS'), { status: 401 })),
      http.post(`${API}/auth/refresh`, () => {
        refreshCalls++
        return HttpResponse.json(session())
      }),
    )
    await api.POST('/api/v1/auth/login', { body: { login: 'owner', password: 'x' } })
    expect(refreshCalls).toBe(0)
  })

  it('reports a network failure as NETWORK, not as a server error', async () => {
    server.use(http.get(`${API}/auth/me`, () => HttpResponse.error()))
    await expect(call(api.GET('/api/v1/auth/me'))).rejects.toMatchObject({ problem: { code: 'NETWORK', status: 0 } })
  })
})

describe('refreshSession', () => {
  it('sends one refresh request for many simultaneous callers (single-flight)', async () => {
    let calls = 0
    server.use(
      http.post(`${API}/auth/refresh`, async ({ request }) => {
        calls++
        expect(request.headers.get('X-Requested-With')).toBe('grocery-erp')
        await new Promise((resolve) => setTimeout(resolve, 20))
        return HttpResponse.json(session(me(), 'once'))
      }),
    )
    const results = await Promise.all([refreshSession(), refreshSession(), refreshSession()])
    expect(calls).toBe(1)
    expect(results.map((r) => r?.accessToken)).toEqual(['once', 'once', 'once'])
  })
})
