import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import type { MovementPage } from '@/shared/api/types'

export interface MovementFilters {
  productId?: number
  batchId?: number
  page: number
}

export const inventoryKeys = {
  all: queryRoots.inventory,
  batches: (productId: number, all: boolean) => ['inventory', 'batches', productId, all] as const,
  movements: (filters: MovementFilters) => ['inventory', 'movements', filters] as const,
}

export const MOVEMENTS_PAGE_SIZE = 50

export { productBatchesQuery as batchesQuery } from '@/shared/api/lookups'

export function movementsQuery(filters: MovementFilters) {
  return queryOptions({
    queryKey: inventoryKeys.movements(filters),
    queryFn: () =>
      call<MovementPage>(
        api.GET('/api/v1/movements', {
          params: {
            query: {
              ...(filters.productId !== undefined ? { productId: filters.productId } : {}),
              ...(filters.batchId !== undefined ? { batchId: filters.batchId } : {}),
              page: filters.page,
              size: MOVEMENTS_PAGE_SIZE,
            },
          },
        }),
      ),
    placeholderData: keepPreviousData,
  })
}
