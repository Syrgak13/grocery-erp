import { useQuery } from '@tanstack/react-query'
import Big from 'big.js'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerSaleView, type SaleOwnerLine, type SaleStaffLine } from '@/shared/api/types'
import { useAuth } from '@/shared/auth/useAuth'
import { formatInstant, todayBusinessDate } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { Receipt } from './Receipt'
import { saleQuery, storeQuery } from './salesApi'

/** Карточка продажи (FR-099): строки с распределением по партиям; себестоимость и прибыль — только OWNER. */
export function SaleDetailPage() {
  const { t } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const { user } = useAuth()
  const id = Number(useParams().id)
  const query = useQuery({ ...saleQuery(id), enabled: Number.isInteger(id) && id > 0 })
  const store = useQuery(storeQuery())
  const [receipt, setReceipt] = useState(false)
  const sale = query.data
  const owner = sale ? isOwnerSaleView(sale) : false

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={sale ? t('detail.title', { number: sale.number }) : t('history.title')}
        actions={
          <div className="flex gap-2">
            {sale && (
              <Button variant="outline" onClick={() => setReceipt(!receipt)}>
                {t('detail.print')}
              </Button>
            )}
            {sale && (owner || sale.businessDate === todayBusinessDate()) && (
              <Button asChild variant="outline">
                <Link to={`/returns/new?saleId=${sale.id}`}>{t('detail.return')}</Link>
              </Button>
            )}
            <Button asChild variant="outline">
              <Link to="/sales">{t('detail.back')}</Link>
            </Button>
          </div>
        }
      />
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {sale && (
        <>
          <Card>
            <CardContent className="grid gap-2 pt-4 text-sm sm:grid-cols-3">
              <p>
                <span className="text-muted-foreground">{t('detail.postedAt')}: </span>
                {formatInstant(sale.postedAt)}
              </p>
              <p>
                <span className="text-muted-foreground">{t('detail.cashier')}: </span>
                {sale.cashier.fullName ?? tc('dash')}
              </p>
              <p>
                <span className="text-muted-foreground">{t('detail.method')}: </span>
                {t(`payment.methods.${sale.paymentMethod}`)}
              </p>
            </CardContent>
          </Card>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('pos.columns.product')}</TableHead>
                  <TableHead className="text-right">{t('pos.columns.quantity')}</TableHead>
                  <TableHead className="text-right">{t('pos.columns.price')}</TableHead>
                  <TableHead className="text-right">{t('pos.columns.discount')}</TableHead>
                  <TableHead className="text-right">{t('pos.columns.total')}</TableHead>
                  <TableHead>{t('detail.batches')}</TableHead>
                  {owner && <TableHead className="text-right">{t('detail.cost')}</TableHead>}
                </TableRow>
              </TableHeader>
              <TableBody>
                {(sale.lines as (SaleStaffLine | SaleOwnerLine)[]).map((line) => (
                  <TableRow key={line.lineNo}>
                    <TableCell className="font-medium">{line.productName}</TableCell>
                    <TableCell className="text-right tabular-nums">
                      {formatQuantityNumber(line.quantity, line.unit)} {tc(`units.${line.unit}`)}
                    </TableCell>
                    <TableCell className="text-right tabular-nums">{formatAmount(line.basePrice)}</TableCell>
                    <TableCell className="text-right tabular-nums">
                      {formatAmount(new Big(line.lineDiscountAmount).plus(line.receiptDiscountAmount).plus(line.markdownAmount))}
                    </TableCell>
                    <TableCell className="text-right font-medium tabular-nums">{formatAmount(line.totalAmount)}</TableCell>
                    <TableCell className="text-xs">
                      {line.allocations.map((part) => (
                        <p key={part.batchId}>
                          {t('detail.batchPart', {
                            number: part.batchNumber ?? part.batchId,
                            qty: formatQuantityNumber(part.quantity, line.unit),
                            price: formatAmount(part.unitPrice),
                          })}
                          {part.manual && <span className="text-muted-foreground"> · {t('detail.manual')}</span>}
                        </p>
                      ))}
                    </TableCell>
                    {'costAmount' in line && <TableCell className="text-right tabular-nums">{formatAmount(line.costAmount)}</TableCell>}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          <Card>
            <CardContent className="flex flex-col gap-1 pt-4 text-sm">
              <p className="flex justify-between">
                <span>{t('detail.gross')}</span>
                <span className="tabular-nums">{formatMoney(sale.grossAmount)}</span>
              </p>
              <p className="flex justify-between">
                <span>{sale.receiptDiscountPct ? t('detail.receiptPct', { pct: sale.receiptDiscountPct }) : t('detail.discount')}</span>
                <span className="tabular-nums">{formatMoney(sale.discountAmount)}</span>
              </p>
              <p className="flex justify-between text-base font-semibold">
                <span>{t('detail.total')}</span>
                <span className="tabular-nums">{formatMoney(sale.totalAmount)}</span>
              </p>
              {isOwnerSaleView(sale) && (
                <>
                  <p className="flex justify-between">
                    <span>{t('detail.costTotal')}</span>
                    <span className="tabular-nums">{formatMoney(sale.costAmount)}</span>
                  </p>
                  <p className="flex justify-between">
                    <span>{t('detail.profit')}</span>
                    <span className="tabular-nums">{formatMoney(sale.grossProfit)}</span>
                  </p>
                </>
              )}
            </CardContent>
          </Card>
          {receipt && (
            <div className="flex flex-col items-center gap-2">
              <Button onClick={() => window.print()}>{t('detail.print')}</Button>
              <Receipt sale={sale} storeName={user?.store.name ?? ''} storeAddress={store.data?.address ?? null} />
            </div>
          )}
        </>
      )}
    </div>
  )
}
