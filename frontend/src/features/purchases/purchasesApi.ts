import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import type { PurchasePage, PurchaseStatus, PurchaseView, ReceiptTemplate } from '@/shared/api/types'

export const purchaseKeys = {
  all: ['purchases'] as const,
  list: (status: PurchaseStatus | null, page: number) => ['purchases', 'list', status, page] as const,
  one: (id: number) => ['purchases', id] as const,
}

export const PURCHASES_PAGE_SIZE = 20

export function purchasesQuery(status: PurchaseStatus | null, page: number) {
  return queryOptions({
    queryKey: purchaseKeys.list(status, page),
    queryFn: () =>
      call<PurchasePage>(
        api.GET('/api/v1/purchases', {
          params: { query: { ...(status ? { status } : {}), page, size: PURCHASES_PAGE_SIZE } },
        }),
      ),
    placeholderData: keepPreviousData,
  })
}

export function purchaseQuery(id: number) {
  return queryOptions({
    queryKey: purchaseKeys.one(id),
    queryFn: () => call<PurchaseView>(api.GET('/api/v1/purchases/{id}', { params: { path: { id } } })),
  })
}

/** Строки открытого заказа для приёмки по заказу (FR-058); последняя цена — только OWNER. */
export function receiptTemplateQuery(orderId: number, enabled: boolean) {
  return queryOptions({
    queryKey: [...queryRoots.purchaseOrders, 'receipt', orderId] as const,
    queryFn: () =>
      call<ReceiptTemplate>(api.GET('/api/v1/purchase-orders/{id}/receipt-lines', { params: { path: { id: orderId } } })),
    enabled,
    staleTime: 0,
  })
}
