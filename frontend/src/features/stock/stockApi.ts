import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import type { ExpiredPreview, StockCountPage, StockCountView, WriteOffPage, WriteOffView } from '@/shared/api/types'

export const stockKeys = {
  writeOffs: ['write-offs'] as const,
  writeOffList: (page: number) => ['write-offs', 'list', page] as const,
  writeOff: (id: number) => ['write-offs', id] as const,
  expired: ['write-offs', 'expired'] as const,
  counts: ['stock-counts'] as const,
  countList: (page: number) => ['stock-counts', 'list', page] as const,
  count: (id: number) => ['stock-counts', id] as const,
}

export const PAGE_SIZE = 20

export function writeOffsQuery(page: number) {
  return queryOptions({
    queryKey: stockKeys.writeOffList(page),
    queryFn: () => call<WriteOffPage>(api.GET('/api/v1/write-offs', { params: { query: { page, size: PAGE_SIZE } } })),
    placeholderData: keepPreviousData,
  })
}

export function writeOffQuery(id: number) {
  return queryOptions({
    queryKey: stockKeys.writeOff(id),
    queryFn: () => call<WriteOffView>(api.GET('/api/v1/write-offs/{id}', { params: { path: { id } } })),
  })
}

export function expiredPreviewQuery() {
  return queryOptions({
    queryKey: stockKeys.expired,
    queryFn: () => call<ExpiredPreview>(api.POST('/api/v1/write-offs/bulk-expired/preview')),
    staleTime: 0,
  })
}

export function stockCountsQuery(page: number) {
  return queryOptions({
    queryKey: stockKeys.countList(page),
    queryFn: () => call<StockCountPage>(api.GET('/api/v1/stock-counts', { params: { query: { page, size: PAGE_SIZE } } })),
    placeholderData: keepPreviousData,
  })
}

export function stockCountQuery(id: number) {
  return queryOptions({
    queryKey: stockKeys.count(id),
    queryFn: () => call<StockCountView>(api.GET('/api/v1/stock-counts/{id}', { params: { path: { id } } })),
  })
}
