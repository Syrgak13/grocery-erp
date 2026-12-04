import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerReturnView, type ReturnOwnerLine, type ReturnStaffLine } from '@/shared/api/types'
import { useAuth } from '@/shared/auth/useAuth'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { ReturnReceipt } from './ReturnReceipt'
import { returnQuery } from './returnsApi'

/** Карточка возврата: строки, партии, брак; себестоимость — только OWNER. Печать квитанции. */
export function ReturnDetailPage() {
  const { t } = useTranslation('returns')
  const { t: ts } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const { user } = useAuth()
  const id = Number(useParams().id)
  const query = useQuery({ ...returnQuery(id), enabled: Number.isInteger(id) && id > 0 })
  const [receipt, setReceipt] = useState(false)
  const doc = query.data
  const owner = doc ? isOwnerReturnView(doc) : false

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={doc ? t('detail.title', { number: doc.number }) : t('list.title')}
        description={doc ? t('detail.sale', { number: doc.saleNumber, date: formatBusinessDate(doc.saleDate) }) : undefined}
        actions={
          <div className="flex gap-2">
            {doc && (
              <Button variant="outline" onClick={() => setReceipt(!receipt)}>
                {t('detail.print')}
              </Button>
            )}
            <Button asChild variant="outline">
              <Link to="/returns">{t('detail.back')}</Link>
            </Button>
          </div>
        }
      />
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {doc && (
        <>
          <Card>
            <CardContent className="grid gap-2 pt-4 text-sm sm:grid-cols-3">
              <p>
                <span className="text-muted-foreground">{t('detail.postedAt')}: </span>
                {formatInstant(doc.postedAt)}
              </p>
              <p>
                <span className="text-muted-foreground">{t('detail.postedBy')}: </span>
                {doc.postedBy.fullName ?? tc('dash')}
              </p>
              <p>
                <span className="text-muted-foreground">{t('detail.method')}: </span>
                {ts(`payment.methods.${doc.refundMethod}`)}
              </p>
              {doc.reasonComment && (
                <p className="sm:col-span-3">
                  <span className="text-muted-foreground">{t('detail.comment')}: </span>
                  {doc.reasonComment}
                </p>
              )}
              <p className="sm:col-span-3">
                <Link className="text-primary underline-offset-4 hover:underline" to={`/sales/${doc.saleId}`}>
                  {t('detail.sale', { number: doc.saleNumber, date: formatBusinessDate(doc.saleDate) })}
                </Link>
              </p>
            </CardContent>
          </Card>
          {doc.damagedWriteOff && (
            <Alert variant="warning">
              <Link className="underline-offset-4 hover:underline" to={`/write-offs/${doc.damagedWriteOff.id}`}>
                {t('detail.writeOff', { number: doc.damagedWriteOff.number })}
              </Link>
            </Alert>
          )}
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('form.columns.product')}</TableHead>
                  <TableHead className="text-right">{t('form.columns.quantity')}</TableHead>
                  <TableHead>{t('form.columns.condition')}</TableHead>
                  <TableHead>{t('detail.parts')}</TableHead>
                  <TableHead className="text-right">{t('form.columns.refund')}</TableHead>
                  {owner && <TableHead className="text-right">{t('detail.unitCost')}</TableHead>}
                  {owner && <TableHead className="text-right">{t('detail.cost')}</TableHead>}
                </TableRow>
              </TableHeader>
              <TableBody>
                {(doc.lines as (ReturnStaffLine | ReturnOwnerLine)[]).map((line) => (
                  <TableRow key={line.lineNo}>
                    <TableCell className="font-medium">{line.productName}</TableCell>
                    <TableCell className="text-right tabular-nums">
                      {formatQuantityNumber(line.quantity, line.unit)} {tc(`units.${line.unit}`)}
                    </TableCell>
                    <TableCell>
                      <Badge variant={line.condition === 'DAMAGED' || line.forcedDamaged ? 'warning' : 'success'}>
                        {t(`condition.${line.forcedDamaged ? 'DAMAGED' : line.condition}`)}
                      </Badge>
                      {line.forcedDamaged && <span className="ml-2 text-xs text-muted-foreground">{t('detail.forced')}</span>}
                    </TableCell>
                    <TableCell className="text-xs">
                      {line.parts.map((part) => (
                        <p key={part.batchId}>
                          {t('detail.part', {
                            number: part.batchNumber ?? part.batchId,
                            qty: formatQuantityNumber(part.quantity, line.unit),
                          })}
                          {part.damaged && <span className="text-muted-foreground"> · {t('receipt.damaged')}</span>}
                        </p>
                      ))}
                    </TableCell>
                    <TableCell className="text-right font-medium tabular-nums">{formatAmount(line.refundAmount)}</TableCell>
                    {'unitCost' in line && <TableCell className="text-right tabular-nums">{formatAmount(line.unitCost)}</TableCell>}
                    {'costAmount' in line && <TableCell className="text-right tabular-nums">{formatAmount(line.costAmount)}</TableCell>}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          <Card>
            <CardContent className="flex flex-col gap-1 pt-4 text-sm">
              <p className="flex justify-between text-base font-semibold">
                <span>{t('receipt.total')}</span>
                <span className="tabular-nums">{formatMoney(doc.refundAmount)}</span>
              </p>
              {isOwnerReturnView(doc) && (
                <p className="flex justify-between">
                  <span>{t('detail.costTotal')}</span>
                  <span className="tabular-nums">{formatMoney(doc.costAmount)}</span>
                </p>
              )}
            </CardContent>
          </Card>
          {receipt && (
            <div className="flex flex-col items-center gap-2">
              <Button onClick={() => window.print()}>{t('detail.print')}</Button>
              <ReturnReceipt doc={doc} storeName={user?.store.name ?? ''} />
            </div>
          )}
        </>
      )}
    </div>
  )
}
