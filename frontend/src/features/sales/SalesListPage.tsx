import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { PAYMENT_METHODS, type PaymentMethod } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatAmount } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { salesQuery, type SaleFilters } from './salesApi'

const selectClass = 'h-10 rounded-md border border-input bg-card px-3 text-sm'

/** P13. История продаж (FR-099): STAFF — свои за сегодня (фильтрует сервер), OWNER — все с фильтрами и прибылью. */
export function SalesListPage() {
  const { t } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const [filters, setFilters] = useState<SaleFilters>({})
  const [page, setPage] = useState(0)
  const list = useQuery(salesQuery(isOwner ? filters : {}, page))
  const data = list.data
  const change = (patch: SaleFilters) => {
    setFilters((current) => ({ ...current, ...patch }))
    setPage(0)
  }

  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('history.title')} description={isOwner ? t('history.ownerDescription') : t('history.staffDescription')} />
      {isOwner && (
        <div className="flex flex-wrap items-end gap-3">
          <FormField label={t('history.from')}>
            <Input type="date" value={filters.from ?? ''} onChange={(event) => change({ from: event.target.value || undefined })} />
          </FormField>
          <FormField label={t('history.to')}>
            <Input type="date" value={filters.to ?? ''} onChange={(event) => change({ to: event.target.value || undefined })} />
          </FormField>
          <FormField label={t('history.method')}>
            <select
              className={selectClass}
              value={filters.paymentMethod ?? ''}
              onChange={(event) => change({ paymentMethod: (event.target.value || undefined) as PaymentMethod | undefined })}
            >
              <option value="">{t('history.anyMethod')}</option>
              {PAYMENT_METHODS.map((method) => (
                <option key={method} value={method}>
                  {t(`payment.methods.${method}`)}
                </option>
              ))}
            </select>
          </FormField>
        </div>
      )}
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && <Alert variant="danger">{problemText(problemOf(list.error))}</Alert>}
      {data && data.items.length === 0 && <Alert variant="info">{t('history.empty')}</Alert>}
      {data && data.items.length > 0 && (
        <>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('history.columns.number')}</TableHead>
                  <TableHead>{t('history.columns.time')}</TableHead>
                  <TableHead>{t('history.columns.cashier')}</TableHead>
                  <TableHead>{t('history.columns.method')}</TableHead>
                  <TableHead className="text-right">{t('history.columns.lines')}</TableHead>
                  <TableHead className="text-right">{t('history.columns.discount')}</TableHead>
                  <TableHead className="text-right">{t('history.columns.total')}</TableHead>
                  {isOwner && <TableHead className="text-right">{t('history.columns.profit')}</TableHead>}
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((item) => (
                  <TableRow key={item.id}>
                    <TableCell>
                      <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/sales/${item.id}`}>
                        {item.number}
                      </Link>
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(item.postedAt)}</TableCell>
                    <TableCell>{item.cashier.fullName ?? tc('dash')}</TableCell>
                    <TableCell>{t(`payment.methods.${item.paymentMethod}`)}</TableCell>
                    <TableCell className="text-right tabular-nums">{item.lineCount}</TableCell>
                    <TableCell className="text-right tabular-nums">{formatAmount(item.discountAmount)}</TableCell>
                    <TableCell className="text-right font-medium tabular-nums">{formatAmount(item.totalAmount)}</TableCell>
                    {isOwner && <TableCell className="text-right tabular-nums">{item.grossProfit ? formatAmount(item.grossProfit) : tc('dash')}</TableCell>}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          {data.totalPages > 1 && (
            <nav className="flex items-center justify-between gap-2">
              <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
                {t('history.prev')}
              </Button>
              <span className="text-sm text-muted-foreground">{t('history.page', { page: page + 1, total: data.totalPages })}</span>
              <Button variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>
                {t('history.next')}
              </Button>
            </nav>
          )}
        </>
      )}
    </div>
  )
}
