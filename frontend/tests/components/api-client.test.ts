import { http, HttpResponse } from 'msw'
import { setupServer } from 'msw/node'
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { isProblem, problemText } from '@/shared/api/problem'

// MSW подменяет backend: проверяем, что ответ 401 в формате RFC 9457 разбирается и переводится.
const server = setupServer(
  http.get('http://localhost/api/v1/products', ({ request }) =>
    HttpResponse.json(
      {
        type: '/problems/unauthenticated',
        title: 'Требуется вход',
        status: 401,
        code: 'UNAUTHENTICATED',
        requestId: request.headers.get('X-Requested-With') === 'grocery-erp' ? 'ok' : 'missing-header',
      },
      { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
    ),
  ),
)

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))
afterEach(() => server.resetHandlers())
afterAll(() => server.close())

describe('api client', () => {
  it('sends X-Requested-With and turns a problem response into Russian text', async () => {
    const { api } = await import('@/shared/api/client')
    // Маршрутов в спецификации пока нет (Sprint 0), поэтому путь приводится к never.
    const result = await api.GET('/api/v1/products' as never, { baseUrl: 'http://localhost' } as never)
    const error: unknown = result.error
    expect(result.response.status).toBe(401)
    expect(isProblem(error)).toBe(true)
    if (isProblem(error)) {
      expect(error.requestId).toBe('ok')
      expect(problemText(error)).toBe('Войдите в систему, чтобы продолжить.')
    }
  })
})
