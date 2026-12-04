import { setAccessToken } from '@/shared/auth/tokenStore'
import type { LoginResponse } from './types'

export const REFRESH_PATH = '/api/v1/auth/refresh'
export const CSRF_HEADER = { 'X-Requested-With': 'grocery-erp' } as const

let inFlight: Promise<LoginResponse | null> | null = null

/**
 * Обновить сеанс по refresh-cookie (SECURITY §2.5). Один запрос на всё приложение (single-flight):
 * несколько одновременных 401 ждут один и тот же refresh. Между вкладками — блокировка
 * `navigator.locks`, иначе две вкладки отправили бы один токен и сервер счёл бы это кражей.
 * Возвращает новый ответ входа или `null`, если сеанс закончился. Нет сети — исключение:
 * сеанс, возможно, жив, и выходить из системы нельзя.
 */
export function refreshSession(): Promise<LoginResponse | null> {
  if (!inFlight) {
    inFlight = withCrossTabLock(doRefresh).finally(() => {
      inFlight = null
    })
  }
  return inFlight
}

async function doRefresh(): Promise<LoginResponse | null> {
  const url = typeof window === 'undefined' ? REFRESH_PATH : new URL(REFRESH_PATH, window.location.origin).toString()
  const response = await fetch(url, {
    method: 'POST',
    credentials: 'same-origin',
    headers: CSRF_HEADER,
  })
  if (!response.ok) {
    setAccessToken(null)
    return null
  }
  const body = (await response.json()) as LoginResponse
  setAccessToken(body.accessToken)
  return body
}

function withCrossTabLock<T>(task: () => Promise<T>): Promise<T> {
  const locks = typeof navigator !== 'undefined' ? navigator.locks : undefined
  if (locks?.request) {
    return locks.request('grocery-erp-auth-refresh', task)
  }
  return task()
}
