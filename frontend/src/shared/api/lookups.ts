import { queryOptions } from '@tanstack/react-query'
import { api } from './client'
import { call } from './call'
import type { ProductPage, SupplierView } from './types'

/**
 * Запросы, которые нужны нескольким функциям (приёмке — товары и поставщики): функции не импортируют
 * друг друга (eslint), поэтому общие запросы и корни ключей кэша живут здесь.
 */
export const queryRoots = {
  products: ['products'] as const,
  suppliers: ['suppliers'] as const,
  inventory: ['inventory'] as const,
}

/** Поиск товара по названию, коду или штрихкоду — первые 8 действующих. */
export function productSearchQuery(q: string) {
  return queryOptions({
    queryKey: [...queryRoots.products, 'search', q] as const,
    queryFn: () =>
      call<ProductPage>(api.GET('/api/v1/products', { params: { query: { q, active: true, page: 0, size: 8, sort: 'name,asc' } } })),
    enabled: q.length > 0,
  })
}

/** Список поставщиков: OWNER получает контакты и сроки, STAFF — только id и название (FR-047). */
export function suppliersQuery(includeArchived = false) {
  return queryOptions({
    queryKey: [...queryRoots.suppliers, 'list', includeArchived] as const,
    queryFn: () =>
      call<SupplierView[]>(api.GET('/api/v1/suppliers', { params: { query: includeArchived ? { includeArchived: true } : {} } })),
  })
}
