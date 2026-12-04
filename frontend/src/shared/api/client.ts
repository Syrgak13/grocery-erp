import createClient, { type Middleware } from 'openapi-fetch'
import { getAccessToken, notifySessionEnded } from '@/shared/auth/tokenStore'
import { CSRF_HEADER, REFRESH_PATH, refreshSession } from './refresh'
import type { paths } from './schema'

/** Абсолютный адрес того же домена: так запросы одинаково работают в браузере и в тестах (jsdom). */
function apiOrigin(): string {
  return typeof window === 'undefined' ? '' : window.location.origin
}

/** Маршруты, где 401 означает неверные данные, а не истёкший access-токен. */
const NO_RETRY_PATHS = ['/api/v1/auth/login', REFRESH_PATH, '/api/v1/stores/register']

const retryCopies = new WeakMap<Request, Request>()

/**
 * Добавляет `Authorization: Bearer` и при 401 один раз обновляет сеанс и повторяет запрос
 * (ARCHITECTURE §6.4). Если refresh не удался — сеанс закончен, интерфейс ведёт на вход.
 */
export const authMiddleware: Middleware = {
  onRequest({ request }) {
    const token = getAccessToken()
    if (token) {
      request.headers.set('Authorization', `Bearer ${token}`)
    }
    if (!NO_RETRY_PATHS.some((path) => new URL(request.url, 'http://localhost').pathname === path)) {
      retryCopies.set(request, request.clone())
    }
    return request
  },
  async onResponse({ request, response }) {
    const copy = retryCopies.get(request)
    retryCopies.delete(request)
    if (response.status !== 401 || !copy) {
      return response
    }
    let refreshed
    try {
      refreshed = await refreshSession()
    } catch {
      // Нет сети: не завершаем сеанс, вызывающий код покажет ошибку связи
      return response
    }
    if (!refreshed) {
      notifySessionEnded()
      return response
    }
    copy.headers.set('Authorization', `Bearer ${refreshed.accessToken}`)
    return fetch(copy)
  },
}

/**
 * HTTP-клиент API, типизированный по docs/api/openapi.json (ADR-0011): `npm run gen:api`.
 * API на том же домене — CORS не нужен (SECURITY §5); X-Requested-With обязателен для refresh.
 */
export const api = createClient<paths>({
  baseUrl: apiOrigin(),
  headers: CSRF_HEADER,
  credentials: 'same-origin',
  // Глобальный fetch берётся в момент вызова, а не создания клиента (нужно для подмены в тестах MSW)
  fetch: (request) => globalThis.fetch(request),
})
api.use(authMiddleware)
