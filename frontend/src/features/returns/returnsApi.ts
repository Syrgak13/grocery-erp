import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import type { CreateReturnRequest, ReturnableSale, ReturnPage, ReturnView } from '@/shared/api/types'

export const returnKeys = {
  all: ['returns'] as const,
  list: (filters: ReturnFilters, page: number) => ['returns', 'list', filters, page] as const,
  doc: (id: number) => ['returns', id] as const,
  returnable: (saleId: number) => ['returns', 'returnable', saleId] as const,
}

export const PAGE_SIZE = 20

export interface ReturnFilters {
  from?: string | undefined
  to?: string | undefined
}

export function returnsQuery(filters: ReturnFilters, page: number) {
  return queryOptions({
    queryKey: returnKeys.list(filters, page),
    queryFn: () => {
      const query = Object.fromEntries(Object.entries(filters).filter(([, value]) => value !== undefined))
      return call<ReturnPage>(api.GET('/api/v1/returns', { params: { query: { ...query, page, size: PAGE_SIZE } } }))
    },
    placeholderData: keepPreviousData,
  })
}

export function returnQuery(id: number) {
  return queryOptions({
    queryKey: returnKeys.doc(id),
    queryFn: () => call<ReturnView>(api.GET('/api/v1/returns/{id}', { params: { path: { id } } })),
  })
}

/** «Что можно вернуть» всегда свежее: параллельно мог пройти другой возврат по тому же чеку. */
export function returnableQuery(saleId: number) {
  return queryOptions({
    queryKey: returnKeys.returnable(saleId),
    queryFn: () => call<ReturnableSale>(api.GET('/api/v1/sales/{id}/returnable', { params: { path: { id: saleId } } })),
    staleTime: 0,
    retry: false,
  })
}

export function findSaleForReturn(number: number): Promise<ReturnableSale> {
  return call<ReturnableSale>(api.GET('/api/v1/sales/returnable', { params: { query: { number } } }))
}

export function postReturn(body: CreateReturnRequest, key: string): Promise<ReturnView> {
  return call<ReturnView>(api.POST('/api/v1/returns', { body, params: { header: { 'Idempotency-Key': key } } }))
}
