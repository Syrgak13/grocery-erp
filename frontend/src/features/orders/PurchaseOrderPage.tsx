import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { ArrowLeft, Trash2 } from 'lucide-react'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { PurchaseOrderLine, PurchaseOrderView } from '@/shared/api/types'
import { formatBusinessDate, formatInstant, todayBusinessDate } from '@/shared/lib/dates'
import { explanationNumber } from '@/shared/replenishment/explanationNumber'
import { ReplenishmentExplanationText } from '@/shared/replenishment/ReplenishmentExplanation'
import { Alert } from '@/shared/ui/alert'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/shared/ui/alert-dialog'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { OrderStatusBadge } from './OrderStatusBadge'
import { cancelOrder, markOrdered, orderQuery, reschedule, updateOrder } from './ordersApi'

const QTY = /^\d{1,9}([.,]\d{1,3})?$/

/** Карточка заказа поставщику (FR-057, FR-060, BR-150, BR-153). */
export function PurchaseOrderPage() {
  const { t } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const id = Number(useParams().id)
  const valid = Number.isSafeInteger(id) && id > 0
  const query = useQuery({ ...orderQuery(id), enabled: valid })
  const back = (
    <Link to="/purchase-orders" className="inline-flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline">
      <ArrowLeft className="size-4" aria-hidden="true" />
      {t('back')}
    </Link>
  )
  if (!valid || (query.isError && problemOf(query.error).status === 404)) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert variant="info">{t('notFound')}</Alert>
      </div>
    )
  }
  if (query.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
      </div>
    )
  }
  if (!query.data) return <p className="text-muted-foreground">{tc('loading')}</p>
  return (
    <div className="flex flex-col gap-4">
      {back}
      <OrderCard key={query.data.version} order={query.data} />
    </div>
  )
}

function OrderCard({ order }: { order: PurchaseOrderView }) {
  const { t } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const draft = order.status === 'DRAFT'
  const open = order.status === 'ORDERED' || order.status === 'PARTIALLY_RECEIVED'
  const [quantities, setQuantities] = useState<Record<number, string>>(() =>
    Object.fromEntries(order.lines.map((line) => [line.productId, new Big(line.orderedQty).toString()])),
  )
  const [dateDialog, setDateDialog] = useState<'order' | 'reschedule' | null>(null)
  const kept = order.lines.filter((line) => quantities[line.productId] !== undefined)
  const dirty = order.lines.some((line) => quantities[line.productId] !== new Big(line.orderedQty).toString())
  const invalid = kept.length === 0 || kept.some((line) => !QTY.test((quantities[line.productId] ?? '').trim()))

  const done = (message: string) => (saved: PurchaseOrderView) => {
    toast.success(message)
    queryClient.setQueryData([...queryRoots.purchaseOrders, saved.id], saved)
    void queryClient.invalidateQueries({ queryKey: queryRoots.purchaseOrders })
    void queryClient.invalidateQueries({ queryKey: queryRoots.replenishment })
  }
  const fail = (error: unknown) => toast.error(problemText(problemOf(error)))

  const save = useMutation({
    mutationFn: () =>
      updateOrder(order.id, {
        supplierId: order.supplier.id,
        ...(order.expectedDate ? { expectedDate: order.expectedDate } : {}),
        ...(order.comment ? { comment: order.comment } : {}),
        lines: kept.map((line) => ({ productId: line.productId, quantity: (quantities[line.productId] ?? '').trim().replace(',', '.') })),
        version: order.version,
      }),
    onSuccess: done(t('actions.saved')),
    onError: fail,
  })
  const cancel = useMutation({ mutationFn: () => cancelOrder(order.id), onSuccess: done(t('actions.cancelled')), onError: fail })

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center gap-3">
        <h1 className="text-2xl font-semibold">{t('number', { number: order.number })}</h1>
        <OrderStatusBadge status={order.status} />
        {order.overdueDays > 0 && <Badge variant="danger">{t('overdue', { count: order.overdueDays })}</Badge>}
      </header>
      <Card>
        <CardContent className="grid gap-3 pt-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
          <Info label={t('card.supplier')} value={order.supplier.name ?? tc('dash')} />
          <Info label={t('card.expectedDate')} value={order.expectedDate ? formatBusinessDate(order.expectedDate) : t('card.noDate')} />
          <Info label={t('card.created')} value={formatInstant(order.createdAt)} />
          {order.orderedAt && <Info label={t('card.ordered')} value={formatInstant(order.orderedAt)} />}
          {order.closedAt && <Info label={t('card.closed')} value={formatInstant(order.closedAt)} />}
          {order.comment && <Info label={t('card.comment')} value={order.comment} />}
        </CardContent>
      </Card>
      <Card className="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('columns.product')}</TableHead>
              <TableHead className="text-right">{t('columns.ordered')}</TableHead>
              <TableHead className="text-right">{t('columns.received')}</TableHead>
              <TableHead className="text-right">{t('columns.cancelled')}</TableHead>
              <TableHead className="text-right">{t('columns.expected')}</TableHead>
              {draft && <TableHead className="w-10" />}
            </TableRow>
          </TableHeader>
          <TableBody>
            {kept.map((line) => (
              <LineRow
                key={line.id}
                line={line}
                draft={draft}
                quantity={quantities[line.productId] ?? ''}
                onQuantity={(value) => setQuantities((current) => ({ ...current, [line.productId]: value }))}
                onRemove={() =>
                  setQuantities((current) => Object.fromEntries(Object.entries(current).filter(([key]) => Number(key) !== line.productId)))
                }
              />
            ))}
          </TableBody>
        </Table>
      </Card>
      <div className="flex flex-wrap justify-end gap-2 border-t pt-4">
        {(draft || open) && (
          <AlertDialog>
            <AlertDialogTrigger asChild>
              <Button variant="ghost" disabled={cancel.isPending}>
                {draft ? t('actions.cancelDraft') : t('actions.cancel')}
              </Button>
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogTitle>{draft ? t('actions.cancelDraft') : t('actions.cancel')}</AlertDialogTitle>
              <AlertDialogDescription>{t('actions.cancelConfirm')}</AlertDialogDescription>
              <AlertDialogFooter>
                <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
                <AlertDialogAction onClick={() => cancel.mutate()}>{t('dateDialog.confirm')}</AlertDialogAction>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
        )}
        {draft && (
          <>
            <Button variant="outline" disabled={!dirty || invalid || save.isPending} onClick={() => save.mutate()}>
              {t('actions.save')}
            </Button>
            <Button disabled={dirty} onClick={() => setDateDialog('order')}>
              {t('actions.order')}
            </Button>
          </>
        )}
        {open && (
          <>
            <Button variant="outline" onClick={() => setDateDialog('reschedule')}>
              {t('actions.reschedule')}
            </Button>
            <Button asChild>
              <Link to={`/purchases/new?order=${order.id}`}>{t('actions.receive')}</Link>
            </Button>
          </>
        )}
      </div>
      {dateDialog && (
        <DateDialog
          mode={dateDialog}
          initial={order.expectedDate ?? ''}
          onClose={() => setDateDialog(null)}
          onSubmit={(date) => (dateDialog === 'order' ? markOrdered(order.id, date) : reschedule(order.id, date))}
          onDone={done(dateDialog === 'order' ? t('actions.ordered') : t('actions.rescheduled'))}
        />
      )}
    </div>
  )
}

function Info({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <p className="text-muted-foreground">{label}</p>
      <p className="font-medium">{value}</p>
    </div>
  )
}

function LineRow({
  line,
  draft,
  quantity,
  onQuantity,
  onRemove,
}: {
  line: PurchaseOrderLine
  draft: boolean
  quantity: string
  onQuantity: (value: string) => void
  onRemove: () => void
}) {
  const { t } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const [open, setOpen] = useState(false)
  const unit = line.unit ? tc(`units.${line.unit}`) : ''
  const name = line.productName ?? tc('dash')
  const changed = line.recommendedQty !== null && !new Big(line.recommendedQty).eq(line.orderedQty)
  return (
    <>
      <TableRow>
        <TableCell>
          <span className="font-medium">{name}</span>
          {changed && line.recommendedQty && (
            <p className="text-xs text-muted-foreground">{t('changedFromRecommendation', { qty: explanationNumber(line.recommendedQty) })}</p>
          )}
          {line.explanation && (
            <Button variant="link" size="sm" className="h-auto px-0" aria-expanded={open} onClick={() => setOpen(!open)}>
              {t('showExplanation')}
            </Button>
          )}
        </TableCell>
        <TableCell className="text-right tabular-nums">
          {draft ? (
            <Input
              className="ml-auto w-28 text-right"
              inputMode="decimal"
              autoComplete="off"
              aria-label={t('actions.quantity', { name })}
              aria-invalid={!QTY.test(quantity.trim())}
              value={quantity}
              onChange={(event) => onQuantity(event.target.value)}
            />
          ) : (
            `${explanationNumber(line.orderedQty)} ${unit}`
          )}
        </TableCell>
        <TableCell className="text-right tabular-nums">
          {explanationNumber(line.receivedQty)} {unit}
        </TableCell>
        <TableCell className="text-right tabular-nums">
          {explanationNumber(line.cancelledQty)} {unit}
        </TableCell>
        <TableCell className="text-right font-medium tabular-nums">
          {explanationNumber(line.expectedQty)} {unit}
        </TableCell>
        {draft && (
          <TableCell>
            <Button variant="ghost" size="icon" aria-label={t('actions.removeLine', { name })} onClick={onRemove}>
              <Trash2 aria-hidden="true" />
            </Button>
          </TableCell>
        )}
      </TableRow>
      {open && line.explanation && (
        <TableRow>
          <TableCell colSpan={draft ? 6 : 5}>
            <ReplenishmentExplanationText explanation={line.explanation} />
          </TableCell>
        </TableRow>
      )}
    </>
  )
}

function DateDialog({
  mode,
  initial,
  onClose,
  onSubmit,
  onDone,
}: {
  mode: 'order' | 'reschedule'
  initial: string
  onClose: () => void
  onSubmit: (date: string) => Promise<PurchaseOrderView>
  onDone: (saved: PurchaseOrderView) => void
}) {
  const { t } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const inputId = useId()
  const [value, setValue] = useState(initial || todayBusinessDate())
  const run = useMutation({
    mutationFn: () => onSubmit(value),
    onSuccess: (saved) => {
      onDone(saved)
      onClose()
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  return (
    <Dialog open onOpenChange={(next) => !next && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{mode === 'order' ? t('dateDialog.orderTitle') : t('dateDialog.rescheduleTitle')}</DialogTitle>
          <DialogDescription>{t('dateDialog.description')}</DialogDescription>
        </DialogHeader>
        <div className="flex flex-col gap-1.5">
          <Label htmlFor={inputId}>{t('card.expectedDate')}</Label>
          <Input id={inputId} type="date" value={value} onChange={(event) => setValue(event.target.value)} />
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            {tc('actions.cancel')}
          </Button>
          <Button disabled={!value || run.isPending} onClick={() => run.mutate()}>
            {t('dateDialog.confirm')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
