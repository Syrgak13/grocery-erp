import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { PurchaseStatus } from '@/shared/api/types'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { PurchaseStatusBadge } from './PurchaseStatusBadge'
import { purchasesQuery } from './purchasesApi'

const STATUSES: readonly PurchaseStatus[] = ['DRAFT', 'POSTED', 'CANCELLED']

function readStatus(value: string | null): PurchaseStatus | null {
  return STATUSES.find((status) => status === value) ?? null
}

/** P06. Приёмки (FR-051, FR-056): OWNER видит все, STAFF с правом приёмки — только свои. */
export function PurchaseListPage() {
  const { t } = useTranslation('purchases')
  const { t: tc } = useTranslation()
  const statusId = useId()
  const [params, setParams] = useSearchParams()
  const status = readStatus(params.get('status'))
  const pageParam = Number(params.get('page'))
  const page = Number.isSafeInteger(pageParam) && pageParam > 0 ? pageParam : 0
  const list = useQuery(purchasesQuery(status, page))
  const data = list.data

  const update = (next: { status?: PurchaseStatus | null; page?: number }) => {
    const search = new URLSearchParams()
    const nextStatus = next.status === undefined ? status : next.status
    if (nextStatus) search.set('status', nextStatus)
    if (next.page) search.set('page', String(next.page))
    setParams(search, { replace: true })
  }

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('list.title')}
        actions={
          <Button asChild>
            <Link to="/purchases/new">
              <Plus aria-hidden="true" />
              {t('list.add')}
            </Link>
          </Button>
        }
      />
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
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('list.loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {data && data.items.length === 0 && <Alert variant="info">{t('list.empty')}</Alert>}
      {data && data.items.length > 0 && (
        <>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('list.columns.number')}</TableHead>
                  <TableHead>{t('list.columns.date')}</TableHead>
                  <TableHead>{t('list.columns.supplier')}</TableHead>
                  <TableHead>{t('list.columns.invoice')}</TableHead>
                  <TableHead className="text-right">{t('list.columns.lines')}</TableHead>
                  <TableHead className="text-right">{t('list.columns.total')}</TableHead>
                  <TableHead>{t('list.columns.status')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((purchase) => (
                  <TableRow key={purchase.id}>
                    <TableCell>
                      <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/purchases/${purchase.id}`}>
                        {purchase.number !== null ? `№ ${purchase.number}` : t('list.draftNumber')}
                      </Link>
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(purchase.postedAt ?? purchase.createdAt)}</TableCell>
                    <TableCell>{purchase.supplierName ?? tc('dash')}</TableCell>
                    <TableCell>
                      {purchase.invoiceNumber ?? tc('dash')}
                      {purchase.invoiceDate && <span className="text-muted-foreground"> · {formatBusinessDate(purchase.invoiceDate)}</span>}
                    </TableCell>
                    <TableCell className="text-right tabular-nums">{purchase.lineCount}</TableCell>
                    <TableCell className="text-right tabular-nums">{formatMoney(purchase.totalAmount)}</TableCell>
                    <TableCell>
                      <PurchaseStatusBadge status={purchase.status} />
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
    </div>
  )
}
