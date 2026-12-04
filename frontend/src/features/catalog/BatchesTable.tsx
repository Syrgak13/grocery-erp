import { useQuery } from '@tanstack/react-query'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerBatchView, type Unit } from '@/shared/api/types'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Card } from '@/shared/ui/card'
import { Label } from '@/shared/ui/label'
import { Switch } from '@/shared/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { batchesQuery } from './inventoryApi'

/**
 * Партии товара (FR-061, FR-062): по умолчанию только с остатком, в порядке FEFO.
 * Закупочная цена — только в ответе для OWNER (AC-BATCH-06); изменить партию напрямую нельзя (FR-066).
 */
export function BatchesTable({ productId, unit }: { productId: number; unit: Unit }) {
  const { t } = useTranslation('inventory')
  const { t: tc } = useTranslation()
  const switchId = useId()
  const [all, setAll] = useState(false)
  const query = useQuery(batchesQuery(productId, all))
  const batches = query.data ?? []
  const owner = batches.some(isOwnerBatchView)

  return (
    <div className="flex flex-col gap-3">
      <div className="flex items-center gap-2">
        <Switch id={switchId} checked={all} onCheckedChange={setAll} />
        <Label htmlFor={switchId}>{t('batches.showAll')}</Label>
      </div>
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {query.data && batches.length === 0 && <Alert variant="info">{t('batches.empty')}</Alert>}
      {batches.length > 0 && (
        <Card>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t('batches.columns.number')}</TableHead>
                <TableHead>{t('batches.columns.expiry')}</TableHead>
                <TableHead>{t('batches.columns.received')}</TableHead>
                <TableHead className="text-right">{t('batches.columns.initial')}</TableHead>
                <TableHead className="text-right">{t('batches.columns.onHand')}</TableHead>
                {owner && <TableHead className="text-right">{t('batches.columns.unitCost')}</TableHead>}
                <TableHead>{t('batches.columns.status')}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {batches.map((batch) => (
                <TableRow key={batch.id}>
                  <TableCell className="font-mono">{t('batches.number', { number: batch.number })}</TableCell>
                  <TableCell className="tabular-nums">
                    {batch.expiryDate ? formatBusinessDate(batch.expiryDate) : t('batches.noExpiry')}
                    {batch.expired && (
                      <Badge variant="danger" className="ml-2">
                        {t('batches.expired')}
                      </Badge>
                    )}
                  </TableCell>
                  <TableCell className="tabular-nums">{formatInstant(batch.receivedAt)}</TableCell>
                  <TableCell className="text-right tabular-nums">
                    {formatQuantityNumber(batch.initialQty, unit)} {tc(`units.${unit}`)}
                  </TableCell>
                  <TableCell className="text-right font-medium tabular-nums">
                    {formatQuantityNumber(batch.qtyOnHand, unit)} {tc(`units.${unit}`)}
                  </TableCell>
                  {isOwnerBatchView(batch) && <TableCell className="text-right tabular-nums">{formatMoney(batch.unitCost)}</TableCell>}
                  <TableCell>{t(`batches.status.${batch.status}`)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
    </div>
  )
}
