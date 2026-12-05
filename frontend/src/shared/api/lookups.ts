import { queryOptions } from '@tanstack/react-query'
import { api } from './client'
import { call } from './call'
import type { BatchView, CategoryView, ProductPage, SupplierView } from './types'

/**
 * Запросы, которые нужны нескольким функциям (приёмке — товары и поставщики): функции не импортируют
 * друг друга (eslint), поэтому общие запросы и корни ключей кэша живут здесь.
 */
export const queryRoots = {
  products: ['products'] as const,
  suppliers: ['suppliers'] as const,
  inventory: ['inventory'] as const,
  /** Пополнение и заказы зависят друг от друга (E в формуле, Sprint 9): сбрасываются вместе. */
  replenishment: ['replenishment'] as const,
  purchaseOrders: ['purchase-orders'] as const,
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

/** Партии товара в порядке FEFO; all=true — включая закончившиеся (карточка товара, форма списания). */
export function productBatchesQuery(productId: number, all: boolean) {
  return queryOptions({
    queryKey: [...queryRoots.inventory, 'batches', productId, all] as const,
    queryFn: () =>
      call<BatchView[]>(api.GET('/api/v1/products/{id}/batches', { params: { path: { id: productId }, query: { all } } })),
  })
}

/** Категории: выбор охвата инвентаризации (тот же ключ, что у каталога). */
export function categoriesLookupQuery() {
  return queryOptions({
    queryKey: ['categories'] as const,
    queryFn: () => call<CategoryView[]>(api.GET('/api/v1/categories')),
  })
}
