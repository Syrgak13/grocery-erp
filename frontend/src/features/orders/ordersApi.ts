import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import type {
  ExpectedDeliveries,
  PurchaseOrderPage,
  PurchaseOrderRequest,
  PurchaseOrderStatus,
  PurchaseOrderView,
} from '@/shared/api/types'

/** Заказы поставщику (API.md §5.5, FR-057–FR-059). Просрочка зависит от даты — кэш не держим. */
export const ORDERS_PAGE_SIZE = 20

export function ordersQuery(status: PurchaseOrderStatus | null, page: number) {
  return queryOptions({
    queryKey: [...queryRoots.purchaseOrders, 'list', status, page] as const,
    queryFn: () =>
      call<PurchaseOrderPage>(
        api.GET('/api/v1/purchase-orders', { params: { query: { ...(status ? { status } : {}), page, size: ORDERS_PAGE_SIZE } } }),
      ),
    placeholderData: keepPreviousData,
    staleTime: 0,
  })
}

export function orderQuery(id: number) {
  return queryOptions({
    queryKey: [...queryRoots.purchaseOrders, id] as const,
    queryFn: () => call<PurchaseOrderView>(api.GET('/api/v1/purchase-orders/{id}', { params: { path: { id } } })),
    staleTime: 0,
  })
}

export function expectedQuery() {
  return queryOptions({
    queryKey: [...queryRoots.purchaseOrders, 'expected'] as const,
    queryFn: () => call<ExpectedDeliveries>(api.GET('/api/v1/purchase-orders/expected')),
    staleTime: 0,
  })
}

export function updateOrder(id: number, body: PurchaseOrderRequest): Promise<PurchaseOrderView> {
  return call<PurchaseOrderView>(api.PUT('/api/v1/purchase-orders/{id}', { params: { path: { id } }, body }))
}

export function markOrdered(id: number, expectedDate: string): Promise<PurchaseOrderView> {
  return call<PurchaseOrderView>(api.POST('/api/v1/purchase-orders/{id}/order', { params: { path: { id } }, body: { expectedDate } }))
}

export function reschedule(id: number, expectedDate: string): Promise<PurchaseOrderView> {
  return call<PurchaseOrderView>(api.POST('/api/v1/purchase-orders/{id}/reschedule', { params: { path: { id } }, body: { expectedDate } }))
}

export function cancelOrder(id: number): Promise<PurchaseOrderView> {
  return call<PurchaseOrderView>(api.POST('/api/v1/purchase-orders/{id}/cancel', { params: { path: { id } } }))
}
