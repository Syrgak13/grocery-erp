import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { PaymentStatus, PurchaseView, SupplierPurchaseHistory, SupplierPurchaseRow } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'

export const SUPPLIER_UNPAID_TEST_ID = 'supplier-unpaid'
export const SUPPLIER_TOTAL_TEST_ID = 'supplier-total'

interface Period {
  from?: string | undefined
  to?: string | undefined
}

/**
 * История закупок у поставщика (FR-045, AC-SUP-07) и неоплаченное (FR-046, AC-SUP-06). Только OWNER.
 * Без дат — текущий месяц; неоплаченное считается за всё время.
 */
export function SupplierHistoryPage() {
  const { t } = useTranslation('suppliers')
  const { t: tc } = useTranslation()
  const { id } = useParams()
  const supplierId = Number(id)
  const [period, setPeriod] = useState<Period>({})
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: [...queryRoots.suppliers, 'history', supplierId, period] as const,
    queryFn: () => {
      const params = Object.fromEntries(Object.entries(period).filter(([, value]) => value !== undefined))
      return call<SupplierPurchaseHistory>(
        api.GET('/api/v1/suppliers/{id}/purchases', { params: { path: { id: supplierId }, query: params } }),
      )
    },
    enabled: Number.isInteger(supplierId) && supplierId > 0,
    placeholderData: keepPreviousData,
    staleTime: 0,
  })
  const payment = useMutation({
    mutationFn: ({ row, status }: { row: SupplierPurchaseRow; status: PaymentStatus }) =>
      call<PurchaseView>(api.PATCH('/api/v1/purchases/{id}/payment-status', { params: { path: { id: row.id } }, body: { status } })),
    onSuccess: (updated) => {
      void queryClient.invalidateQueries({ queryKey: queryRoots.suppliers })
      void queryClient.invalidateQueries({ queryKey: queryRoots.purchases })
      toast.success(updated.paymentStatus === 'PAID' ? t('history.markedPaid') : t('history.markedUnpaid'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  const data = query.data

  return (
    <div className="flex flex-col gap-4">
      <Link to="/suppliers" className="flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline">
        <ArrowLeft className="size-4" aria-hidden="true" />
        {t('history.back')}
      </Link>
      <PageHeader title={data ? t('history.title', { name: data.supplierName }) : t('history.titleLoading')} description={t('history.description')} />
      <div className="flex flex-wrap items-end gap-3">
        <FormField label={t('history.from')}>
          <Input type="date" value={period.from ?? data?.from ?? ''} onChange={(event) => setPeriod((p) => ({ ...p, from: event.target.value || undefined }))} />
        </FormField>
        <FormField label={t('history.to')}>
          <Input type="date" value={period.to ?? data?.to ?? ''} onChange={(event) => setPeriod((p) => ({ ...p, to: event.target.value || undefined }))} />
        </FormField>
      </div>
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {data && (
        <>
          <div className="grid gap-4 sm:grid-cols-2">
            <Card>
              <CardContent className="flex flex-col gap-1 pt-4">
                <p className="text-sm text-muted-foreground">
                  {t('history.periodTotal', { from: formatBusinessDate(data.from), to: formatBusinessDate(data.to) })}
                </p>
                <p className="text-2xl font-semibold tabular-nums" data-testid={SUPPLIER_TOTAL_TEST_ID}>
                  {formatMoney(data.total)}
                </p>
                <p className="text-sm text-muted-foreground">{t('history.count', { count: data.purchases.length })}</p>
              </CardContent>
            </Card>
            <Card>
              <CardContent className="flex flex-col gap-1 pt-4">
                <p className="text-sm text-muted-foreground">{t('history.unpaid')}</p>
                <p className="text-2xl font-semibold tabular-nums" data-testid={SUPPLIER_UNPAID_TEST_ID}>
                  {formatMoney(data.unpaidTotal)}
                </p>
                <p className="text-sm text-muted-foreground">{t('history.unpaidCount', { count: data.unpaidCount })}</p>
              </CardContent>
            </Card>
          </div>
          {data.purchases.length === 0 ? (
            <Alert variant="info">{t('history.empty')}</Alert>
          ) : (
            <Card className="overflow-x-auto">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>{t('history.columns.number')}</TableHead>
                    <TableHead>{t('history.columns.date')}</TableHead>
                    <TableHead>{t('history.columns.invoice')}</TableHead>
                    <TableHead className="text-right">{t('history.columns.amount')}</TableHead>
                    <TableHead>{t('history.columns.payment')}</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {data.purchases.map((row) => (
                    <TableRow key={row.id}>
                      <TableCell>
                        <Link className="text-primary underline-offset-4 hover:underline" to={`/purchases/${row.id}`}>
                          {t('history.number', { number: row.number })}
                        </Link>
                      </TableCell>
                      <TableCell className="whitespace-nowrap tabular-nums">{formatBusinessDate(row.businessDate)}</TableCell>
                      <TableCell>
                        {[row.invoiceNumber, row.invoiceDate && formatBusinessDate(row.invoiceDate)].filter(Boolean).join(' · ') ||
                          tc('dash')}
                      </TableCell>
                      <TableCell className="text-right tabular-nums">{formatMoney(row.totalAmount)}</TableCell>
                      <TableCell>
                        <div className="flex flex-wrap items-center gap-2">
                          <Badge variant={row.paymentStatus === 'PAID' ? 'success' : 'warning'}>{t(`history.status.${row.paymentStatus}`)}</Badge>
                          <Button
                            size="sm"
                            variant="ghost"
                            disabled={payment.isPending}
                            onClick={() => payment.mutate({ row, status: row.paymentStatus === 'PAID' ? 'UNPAID' : 'PAID' })}
                          >
                            {row.paymentStatus === 'PAID' ? t('history.markUnpaid') : t('history.markPaid')}
                          </Button>
                        </div>
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Card>
          )}
        </>
      )}
    </div>
  )
}
