import { useMutation, useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatAmount } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { findSaleForReturn, returnsQuery, type ReturnFilters } from './returnsApi'

/** P15. Возвраты: поиск чека по номеру (FR-111) и история; STAFF видит свои за сегодня (фильтрует сервер). */
export function ReturnsPage() {
  const { t } = useTranslation('returns')
  const { t: ts } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const navigate = useNavigate()
  const [number, setNumber] = useState('')
  const [filters, setFilters] = useState<ReturnFilters>({})
  const [page, setPage] = useState(0)
  const list = useQuery(returnsQuery(isOwner ? filters : {}, page))
  const data = list.data

  const find = useMutation({
    mutationFn: (value: number) => findSaleForReturn(value),
    onSuccess: (sale) => void navigate(`/returns/new?saleId=${sale.saleId}`),
  })
  const findError = find.error ? problemOf(find.error) : null
  const onFind = (event: FormEvent) => {
    event.preventDefault()
    const value = Number(number.trim())
    if (Number.isInteger(value) && value > 0) find.mutate(value)
  }
  const change = (patch: ReturnFilters) => {
    setFilters((current) => ({ ...current, ...patch }))
    setPage(0)
  }

  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('list.title')} description={isOwner ? t('list.ownerDescription') : t('list.staffDescription')} />
      <Card>
        <CardContent className="pt-4">
          <form className="flex flex-wrap items-end gap-3" onSubmit={onFind}>
            <FormField label={t('find.number')}>
              <Input inputMode="numeric" autoFocus value={number} onChange={(event) => setNumber(event.target.value)} />
            </FormField>
            <Button type="submit" disabled={find.isPending}>
              {t('find.submit')}
            </Button>
          </form>
          {findError && (
            <Alert className="mt-3" variant="danger">
              {findError.code === 'NOT_FOUND' ? t('find.notFound', { number: number.trim() }) : problemText(findError)}
            </Alert>
          )}
        </CardContent>
      </Card>
      {isOwner && (
        <div className="flex flex-wrap items-end gap-3">
          <FormField label={t('list.from')}>
            <Input type="date" value={filters.from ?? ''} onChange={(event) => change({ from: event.target.value || undefined })} />
          </FormField>
          <FormField label={t('list.to')}>
            <Input type="date" value={filters.to ?? ''} onChange={(event) => change({ to: event.target.value || undefined })} />
          </FormField>
        </div>
      )}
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
                  <TableHead>{t('list.columns.time')}</TableHead>
                  <TableHead>{t('list.columns.sale')}</TableHead>
                  <TableHead>{t('list.columns.postedBy')}</TableHead>
                  <TableHead>{t('list.columns.method')}</TableHead>
                  <TableHead className="text-right">{t('list.columns.lines')}</TableHead>
                  <TableHead className="text-right">{t('list.columns.refund')}</TableHead>
                  {isOwner && <TableHead className="text-right">{t('list.columns.cost')}</TableHead>}
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((item) => (
                  <TableRow key={item.id}>
                    <TableCell>
                      <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/returns/${item.id}`}>
                        {item.number}
                      </Link>
                      {item.hasDamaged && (
                        <Badge className="ml-2" variant="warning">
                          {t('list.damaged')}
                        </Badge>
                      )}
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(item.postedAt)}</TableCell>
                    <TableCell>{item.saleNumber ?? tc('dash')}</TableCell>
                    <TableCell>{item.postedBy.fullName ?? tc('dash')}</TableCell>
                    <TableCell>{ts(`payment.methods.${item.refundMethod}`)}</TableCell>
                    <TableCell className="text-right tabular-nums">{item.lineCount}</TableCell>
                    <TableCell className="text-right font-medium tabular-nums">{formatAmount(item.refundAmount)}</TableCell>
                    {isOwner && <TableCell className="text-right tabular-nums">{item.costAmount ? formatAmount(item.costAmount) : tc('dash')}</TableCell>}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          {data.totalPages > 1 && (
            <nav className="flex items-center justify-between gap-2">
              <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
                {t('list.prev')}
              </Button>
              <span className="text-sm text-muted-foreground">{t('list.page', { page: page + 1, total: data.totalPages })}</span>
              <Button variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>
                {t('list.next')}
              </Button>
            </nav>
          )}
        </>
      )}
    </div>
  )
}
