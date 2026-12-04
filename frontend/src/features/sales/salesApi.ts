import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { ApiError, call } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import type {
  PaymentMethod,
  ProductView,
  SalePage,
  SaleQuote,
  SaleRequest,
  SaleSummary,
  SaleView,
  StoreView,
} from '@/shared/api/types'

export const salesKeys = {
  all: ['sales'] as const,
  list: (filters: SaleFilters, page: number) => ['sales', 'list', filters, page] as const,
  sale: (id: number) => ['sales', id] as const,
  summary: ['sales', 'my-summary'] as const,
  favorites: [...queryRoots.products, 'favorites'] as const,
  store: ['store'] as const,
}

export const PAGE_SIZE = 20

export interface SaleFilters {
  from?: string | undefined
  to?: string | undefined
  paymentMethod?: PaymentMethod | undefined
  number?: number | undefined
}

export function salesQuery(filters: SaleFilters, page: number) {
  return queryOptions({
    queryKey: salesKeys.list(filters, page),
    queryFn: () => {
      const query = Object.fromEntries(Object.entries(filters).filter(([, value]) => value !== undefined))
      return call<SalePage>(api.GET('/api/v1/sales', { params: { query: { ...query, page, size: PAGE_SIZE } } }))
    },
    placeholderData: keepPreviousData,
  })
}

export function saleQuery(id: number) {
  return queryOptions({
    queryKey: salesKeys.sale(id),
    queryFn: () => call<SaleView>(api.GET('/api/v1/sales/{id}', { params: { path: { id } } })),
  })
}

export function mySummaryQuery() {
  return queryOptions({
    queryKey: salesKeys.summary,
    queryFn: () => call<SaleSummary>(api.GET('/api/v1/sales/my-summary')),
  })
}

export function favoritesQuery() {
  return queryOptions({
    queryKey: salesKeys.favorites,
    queryFn: () => call<ProductView[]>(api.GET('/api/v1/products/favorites')),
    staleTime: 60_000,
  })
}

/** Магазин: название и адрес для чека, лимит скидки STAFF (тот же ключ кэша, что у настроек). */
export function storeQuery() {
  return queryOptions({
    queryKey: salesKeys.store,
    queryFn: () => call<StoreView>(api.GET('/api/v1/store')),
    staleTime: 5 * 60_000,
  })
}

/** Точный поиск по штрихкоду или коду (сканер); не найден — null. */
export async function lookupProduct(barcode: string): Promise<ProductView | null> {
  try {
    return await call<ProductView>(api.GET('/api/v1/products/lookup', { params: { query: { barcode } } }))
  } catch (error) {
    if (error instanceof ApiError && error.problem.status === 404) return null
    throw error
  }
}

export function quote(body: Pick<SaleRequest, 'lines' | 'receiptDiscountPct'>, signal?: AbortSignal) {
  return call<SaleQuote>(api.POST('/api/v1/sales/quote', { body, signal: signal ?? null }))
}

/** Паузы повтора при CONCURRENCY_RETRY и REQUEST_IN_PROGRESS (BR-042): 0,5 / 1 / 2 с, тот же ключ. */
export const RETRY_DELAYS_MS = [500, 1000, 2000] as const
const RETRYABLE = new Set(['CONCURRENCY_RETRY', 'REQUEST_IN_PROGRESS'])

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms))

export async function postSale(body: SaleRequest, key: string, delays: readonly number[] = RETRY_DELAYS_MS): Promise<SaleView> {
  for (let attempt = 0; ; attempt++) {
    try {
      return await call<SaleView>(api.POST('/api/v1/sales', { params: { header: { 'Idempotency-Key': key } }, body }))
    } catch (error) {
      const delay = delays[attempt]
      if (error instanceof ApiError && RETRYABLE.has(error.problem.code) && delay !== undefined) {
        await sleep(delay)
        continue
      }
      throw error
    }
  }
}
