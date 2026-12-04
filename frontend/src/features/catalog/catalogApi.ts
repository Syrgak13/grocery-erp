import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import type { CategoryView, PriceChangeView, ProductPage, ProductView } from '@/shared/api/types'

export interface ProductFilters {
  q: string
  categoryId: number | null
  trackExpiry: boolean
  archived: boolean
  lowStock: boolean
  page: number
}

export const catalogKeys = {
  products: ['products'] as const,
  productList: (filters: ProductFilters) => ['products', 'list', filters] as const,
  product: (id: number) => ['products', id] as const,
  priceHistory: (id: number) => ['products', id, 'price-history'] as const,
  categories: ['categories'] as const,
}

export const PAGE_SIZE = 20

export function productsQuery(filters: ProductFilters) {
  return queryOptions({
    queryKey: catalogKeys.productList(filters),
    queryFn: () =>
      call<ProductPage>(
        api.GET('/api/v1/products', {
          params: {
            query: {
              ...(filters.q.trim() ? { q: filters.q.trim() } : {}),
              ...(filters.categoryId !== null ? { categoryId: filters.categoryId } : {}),
              ...(filters.trackExpiry ? { trackExpiry: true } : {}),
              ...(filters.lowStock ? { lowStock: true } : {}),
              active: !filters.archived,
              page: filters.page,
              size: PAGE_SIZE,
              sort: 'name,asc',
            },
          },
        }),
      ),
    placeholderData: keepPreviousData,
  })
}

export function productQuery(id: number) {
  return queryOptions({
    queryKey: catalogKeys.product(id),
    queryFn: () => call<ProductView>(api.GET('/api/v1/products/{id}', { params: { path: { id } } })),
  })
}

export function priceHistoryQuery(id: number) {
  return queryOptions({
    queryKey: catalogKeys.priceHistory(id),
    queryFn: () => call<PriceChangeView[]>(api.GET('/api/v1/products/{id}/price-history', { params: { path: { id } } })),
  })
}

export const categoriesQuery = queryOptions({
  queryKey: catalogKeys.categories,
  queryFn: () => call<CategoryView[]>(api.GET('/api/v1/categories')),
})
