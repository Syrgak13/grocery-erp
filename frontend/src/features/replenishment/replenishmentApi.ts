import { queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import type { ReplenishmentOrderRequest, ReplenishmentRecommendations } from '@/shared/api/types'

/** Фильтр поставщика: число — поставщик, 0 — «Без поставщика», null — все. */
export type SupplierFilter = number | null

/**
 * Рекомендации пополнения (API.md §5.10). Сервер считает их при каждом запросе по текущим данным
 * (D-063), поэтому кэш не держим.
 */
export function recommendationsQuery(supplier: SupplierFilter, urgentOnly: boolean) {
  return queryOptions({
    queryKey: [...queryRoots.replenishment, 'recommendations', supplier, urgentOnly] as const,
    queryFn: () =>
      call<ReplenishmentRecommendations>(
        api.GET('/api/v1/replenishment/recommendations', {
          params: { query: { ...(supplier !== null ? { supplierId: supplier } : {}), ...(urgentOnly ? { urgentOnly } : {}) } },
        }),
      ),
    staleTime: 0,
  })
}

export function createOrder(body: ReplenishmentOrderRequest): Promise<{ orderId: number }> {
  return call<{ orderId: number }>(api.POST('/api/v1/replenishment/orders', { body }))
}
