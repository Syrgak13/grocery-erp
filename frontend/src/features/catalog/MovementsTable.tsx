import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerMovementView, type MovementView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { movementsQuery } from './inventoryApi'

/** Изменение остатка со знаком: «+10», «−2,5». Единицу движение не несёт — до 3 знаков, как у весовых. */
function signed(value: string): string {
  const text = formatQuantityNumber(value, 'KG')
  return value.startsWith('-') ? text : `+${text}`
}

/**
 * Журнал движений (FR-071, FR-074): новые сверху. Стоимость и средняя — только в ответе для OWNER (AC-INV-03).
 * С `productId` — вкладка карточки товара, без него — журнал P10.
 */
export function MovementsTable({ productId }: { productId?: number }) {
  const { t } = useTranslation('inventory')
  const { t: tc } = useTranslation()
  const [page, setPage] = useState(0)
  const query = useQuery(movementsQuery({ ...(productId !== undefined ? { productId } : {}), page }))
  const data = query.data
  const owner = (data?.items ?? []).some(isOwnerMovementView)

  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) {
    return (
      <Alert variant="danger">
        {t('movements.loadFailed')} {problemText(problemOf(query.error))}
      </Alert>
    )
  }
  if (!data || data.items.length === 0) return <Alert variant="info">{t('movements.empty')}</Alert>

  return (
    <div className="flex flex-col gap-3">
      <Card className="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('movements.columns.date')}</TableHead>
              {productId === undefined && <TableHead>{t('movements.columns.product')}</TableHead>}
              <TableHead>{t('movements.columns.type')}</TableHead>
              <TableHead>{t('movements.columns.batch')}</TableHead>
              <TableHead className="text-right">{t('movements.columns.qty')}</TableHead>
              <TableHead className="text-right">{t('movements.columns.after')}</TableHead>
              {owner && <TableHead className="text-right">{t('movements.columns.cost')}</TableHead>}
              {owner && <TableHead className="text-right">{t('movements.columns.avgAfter')}</TableHead>}
              <TableHead>{t('movements.columns.document')}</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {data.items.map((movement) => (
              <TableRow key={movement.id}>
                <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(movement.createdAt)}</TableCell>
                {productId === undefined && (
                  <TableCell>
                    <Link className="text-primary underline-offset-4 hover:underline" to={`/catalog/products/${movement.productId}?tab=movements`}>
                      {movement.productName}
                    </Link>
                  </TableCell>
                )}
                <TableCell>{t(`movements.type.${movement.type}`)}</TableCell>
                <TableCell className="font-mono">{movement.batchNumber ?? tc('dash')}</TableCell>
                <TableCell className="text-right tabular-nums">{signed(movement.qtyDelta)}</TableCell>
                <TableCell className="text-right tabular-nums">{formatQuantityNumber(movement.qtyAfterProduct, 'KG')}</TableCell>
                {isOwnerMovementView(movement) && (
                  <>
                    <TableCell className="text-right tabular-nums">{formatAmount(movement.costAmount)}</TableCell>
                    <TableCell className="text-right tabular-nums">{formatMoney(movement.avgCostAfter)}</TableCell>
                  </>
                )}
                <TableCell>
                  <DocumentLink movement={movement} />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      {data.totalPages > 1 && (
        <nav className="flex items-center justify-between gap-2" aria-label={t('movements.pageOf', { page: data.page + 1, pages: data.totalPages })}>
          <Button variant="outline" disabled={data.page === 0} onClick={() => setPage(data.page - 1)}>
            {t('movements.prev')}
          </Button>
          <span className="text-sm text-muted-foreground">{t('movements.pageOf', { page: data.page + 1, pages: data.totalPages })}</span>
          <Button variant="outline" disabled={data.page + 1 >= data.totalPages} onClick={() => setPage(data.page + 1)}>
            {t('movements.next')}
          </Button>
        </nav>
      )}
    </div>
  )
}

function DocumentLink({ movement }: { movement: MovementView }) {
  const { t } = useTranslation('inventory')
  const { can } = useAccess()
  if (movement.docType === 'PURCHASE' && can('purchase.receive')) {
    return (
      <Link className="text-primary underline-offset-4 hover:underline" to={`/purchases/${movement.docId}`}>
        {t('movements.purchase')}
      </Link>
    )
  }
  if (movement.docType === 'RETURN') {
    return (
      <Link className="text-primary underline-offset-4 hover:underline" to={`/returns/${movement.docId}`}>
        {t('movements.return')}
      </Link>
    )
  }
  return <span className="text-muted-foreground">{movement.docType === 'PURCHASE' ? t('movements.purchase') : movement.docType}</span>
}
