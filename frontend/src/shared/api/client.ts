import createClient from 'openapi-fetch'
import type { paths } from './schema'

/**
 * HTTP-клиент API, типизированный по docs/api/openapi.json (ADR-0011): `npm run gen:api`.
 * API на том же домене — CORS не нужен (SECURITY §5). Заголовок X-Requested-With обязателен
 * для маршрутов refresh-cookie (защита от CSRF); access-токен будет добавляться в Sprint 1.
 */
export const api = createClient<paths>({
  baseUrl: '',
  headers: { 'X-Requested-With': 'grocery-erp' },
  credentials: 'same-origin',
})
