import { useQuery } from '@tanstack/react-query'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { PurchaseOrderStatus } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { explanationNumber } from '@/shared/replenishment/explanationNumber'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { OrderStatusBadge } from './OrderStatusBadge'
import { expectedQuery, ordersQuery } from './ordersApi'

export const EXPECTED_ITEM_TEST_ID = 'expected-delivery'

const TABS = ['orders', 'expected'] as const

const STATUSES: readonly PurchaseOrderStatus[] = ['DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED']

function readStatus(value: string | null): PurchaseOrderStatus | null {
  return STATUSES.find((status) => status === value) ?? null
}

/**
 * «Заказы поставщикам» (FR-057–FR-059): список заказов (OWNER) и ожидаемые поставки с отметкой
 * «просрочено на N дн.» (OWNER и сотрудник с правом приёмки).
 */
export function PurchaseOrdersPage() {
  const { t } = useTranslation('orders')
  const { isOwner } = useAccess()
  const [params, setParams] = useSearchParams()
  const tab = !isOwner || params.get('tab') === 'expected' ? 'expected' : 'orders'
  const select = (next: 'orders' | 'expected') => setParams(next === 'expected' ? { tab: 'expected' } : {}, { replace: true })

  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={isOwner ? t('title') : t('tabs.expected')} />
      {isOwner && (
        <div role="tablist" className="flex gap-2 border-b">
          {TABS.map((item) => (
            <button
              key={item}
              role="tab"
              type="button"
              aria-selected={tab === item}
              className={
                tab === item
                  ? 'border-b-2 border-primary px-3 py-2 text-sm font-medium'
                  : 'px-3 py-2 text-sm text-muted-foreground hover:text-foreground'
              }
              onClick={() => select(item)}
            >
              {t(`tabs.${item}`)}
            </button>
          ))}
        </div>
      )}
      {tab === 'orders' ? <OrdersTab /> : <ExpectedTab />}
    </div>
  )
}

function OrdersTab() {
  const { t } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const statusId = useId()
  const [params, setParams] = useSearchParams()
  const status = readStatus(params.get('status'))
  const pageParam = Number(params.get('page'))
  const page = Number.isSafeInteger(pageParam) && pageParam > 0 ? pageParam : 0
  const list = useQuery(ordersQuery(status, page))
  const data = list.data

  const update = (next: { status?: PurchaseOrderStatus | null; page?: number }) => {
    const search = new URLSearchParams()
    const nextStatus = next.status === undefined ? status : next.status
    if (nextStatus) search.set('status', nextStatus)
    if (next.page) search.set('page', String(next.page))
    setParams(search, { replace: true })
  }

  return (
    <>
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="flex max-w-xs flex-col gap-1.5">
          <Label htmlFor={statusId}>{t('list.statusFilter')}</Label>
          <select
            id={statusId}
            className="h-10 rounded-md border border-input bg-card px-3 text-sm"
            value={status ?? ''}
            onChange={(event) => update({ status: readStatus(event.target.value), page: 0 })}
          >
            <option value="">{t('list.allStatuses')}</option>
            {STATUSES.map((item) => (
              <option key={item} value={item}>
                {t(`status.${item}`)}
              </option>
            ))}
          </select>
        </div>
        <Button asChild variant="outline">
          <Link to="/replenishment">{t('list.toReplenishment')}</Link>
        </Button>
      </div>
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && <Alert variant="danger">{problemText(problemOf(list.error))}</Alert>}
      {data && data.items.length === 0 && <Alert variant="info">{t('list.empty')}</Alert>}
      {data && data.items.length > 0 && (
        <>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('list.columns.number')}</TableHead>
                  <TableHead>{t('list.columns.created')}</TableHead>
                  <TableHead>{t('list.columns.supplier')}</TableHead>
                  <TableHead>{t('list.columns.expectedDate')}</TableHead>
                  <TableHead className="text-right">{t('list.columns.lines')}</TableHead>
                  <TableHead>{t('list.columns.status')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((order) => (
                  <TableRow key={order.id}>
                    <TableCell>
                      <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/purchase-orders/${order.id}`}>
                        {t('shortNumber', { number: order.number })}
                      </Link>
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(order.createdAt)}</TableCell>
                    <TableCell>{order.supplier.name ?? tc('dash')}</TableCell>
                    <TableCell className="whitespace-nowrap">
                      {order.expectedDate ? formatBusinessDate(order.expectedDate) : tc('dash')}
                      {order.overdueDays > 0 && (
                        <Badge variant="danger" className="ml-2">
                          {t('overdue', { count: order.overdueDays })}
                        </Badge>
                      )}
                    </TableCell>
                    <TableCell className="text-right tabular-nums">{order.lineCount}</TableCell>
                    <TableCell>
                      <OrderStatusBadge status={order.status} />
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          {data.totalPages > 1 && (
            <nav className="flex items-center justify-between gap-2" aria-label={t('list.pageOf', { page: data.page + 1, pages: data.totalPages })}>
              <Button variant="outline" disabled={data.page === 0} onClick={() => update({ page: data.page - 1 })}>
                {t('list.prev')}
              </Button>
              <span className="text-sm text-muted-foreground">{t('list.pageOf', { page: data.page + 1, pages: data.totalPages })}</span>
              <Button variant="outline" disabled={data.page + 1 >= data.totalPages} onClick={() => update({ page: data.page + 1 })}>
                {t('list.next')}
              </Button>
            </nav>
          )}
        </>
      )}
    </>
  )
}

/** Ожидаемые поставки (FR-059, BR-152): просроченные сверху, «Принять» ведёт в приёмку по заказу. */
function ExpectedTab() {
  const { t } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const query = useQuery(expectedQuery())
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  const items = query.data.items
  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-muted-foreground">{t('expected.today', { date: formatBusinessDate(query.data.today) })}</p>
      {items.length === 0 && <Alert variant="info">{t('expected.empty')}</Alert>}
      {items.map((item) => (
        <Card key={item.orderId} data-testid={EXPECTED_ITEM_TEST_ID} data-order={item.orderId}>
          <CardContent className="flex flex-col gap-2 pt-4">
            <div className="flex flex-wrap items-center gap-2">
              {isOwner ? (
                <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/purchase-orders/${item.orderId}`}>
                  {t('number', { number: item.number })}
                </Link>
              ) : (
                <span className="font-medium">{t('number', { number: item.number })}</span>
              )}
              <span>{item.supplier.name ?? tc('dash')}</span>
              <span className="text-sm text-muted-foreground">{formatBusinessDate(item.expectedDate)}</span>
              <OrderStatusBadge status={item.status} />
              {item.overdueDays > 0 && <Badge variant="danger">{t('overdue', { count: item.overdueDays })}</Badge>}
              {item.ignored && <Badge variant="neutral">{t('expected.ignored')}</Badge>}
            </div>
            <ul className="text-sm">
              {item.lines.map((line) => (
                <li key={line.productId}>
                  {line.productName ?? tc('dash')} — {explanationNumber(line.expectedQty)} {line.unit ? tc(`units.${line.unit}`) : ''}
                </li>
              ))}
            </ul>
            <div>
              <Button asChild size="sm">
                <Link to={`/purchases/new?order=${item.orderId}`}>{t('expected.receive')}</Link>
              </Button>
            </div>
          </CardContent>
        </Card>
      ))}
    </div>
  )
}
