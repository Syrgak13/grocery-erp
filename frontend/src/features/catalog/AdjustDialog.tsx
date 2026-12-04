import { useMutation, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import { ADJUSTMENT_REASONS, isOwnerProductView, type AdjustmentReason, type ProductView } from '@/shared/api/types'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle, DialogTrigger } from '@/shared/ui/dialog'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { toast } from '@/shared/ui/toast'

const QTY = /^\d+([.,]\d{1,3})?$/
const selectClass = 'h-10 w-full rounded-md border border-input bg-background px-3 text-sm'

/** Быстрая корректировка одного товара (FR-086, AC-ADJ-07): документ инвентаризации из одной строки. */
export function AdjustDialog({ product }: { product: ProductView }) {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const ids = useId()
  const key = useRef(crypto.randomUUID())
  const [open, setOpen] = useState(false)
  const [counted, setCounted] = useState('')
  const [reason, setReason] = useState<AdjustmentReason>('RECOUNT')
  const [comment, setComment] = useState('')
  const [expiryDate, setExpiryDate] = useState('')
  const [unitCost, setUnitCost] = useState('')
  const [error, setError] = useState<string | null>(null)

  const valid = QTY.test(counted.trim())
  const diff = valid ? new Big(counted.trim().replace(',', '.')).minus(product.qtyOnHand) : null
  const surplus = diff !== null && diff.gt(0)
  const needsCost = surplus && isOwnerProductView(product) && product.avgCost === null

  const reset = () => {
    setCounted('')
    setReason('RECOUNT')
    setComment('')
    setExpiryDate('')
    setUnitCost('')
    setError(null)
    key.current = crypto.randomUUID()
  }

  const submit = useMutation({
    mutationFn: () =>
      call(
        api.POST('/api/v1/stock-adjustments', {
          params: { header: { 'Idempotency-Key': key.current } },
          body: {
            productId: product.id,
            countedQty: counted.trim().replace(',', '.'),
            reason,
            ...(comment.trim() ? { comment: comment.trim() } : {}),
            ...(surplus && product.trackExpiry && expiryDate ? { expiryDate } : {}),
            unitCost: needsCost && unitCost.trim() ? unitCost.trim().replace(',', '.') : null,
          },
        }),
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('adjust.done'))
      setOpen(false)
      reset()
    },
    onError: (failure) => setError(problemText(problemOf(failure))),
  })

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        setOpen(next)
        if (!next) reset()
      }}
    >
      <DialogTrigger asChild>
        <Button variant="outline">{t('adjust.open')}</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('adjust.title')}</DialogTitle>
          <DialogDescription>{t('adjust.description')}</DialogDescription>
        </DialogHeader>
        <form
          className="flex flex-col gap-3"
          onSubmit={(event) => {
            event.preventDefault()
            setError(null)
            submit.mutate()
          }}
        >
          <p className="text-sm text-muted-foreground">
            {t('adjust.book', { qty: `${formatQuantityNumber(product.qtyOnHand, product.unit)} ${tc(`units.${product.unit}`)}` })}
          </p>
          <div className="flex flex-col gap-1">
            <Label htmlFor={`${ids}-qty`}>{t('adjust.counted')}</Label>
            <Input id={`${ids}-qty`} inputMode="decimal" value={counted} onChange={(event) => setCounted(event.target.value)} />
          </div>
          <div className="flex flex-col gap-1">
            <Label htmlFor={`${ids}-reason`}>{t('adjust.reason')}</Label>
            <select
              id={`${ids}-reason`}
              className={selectClass}
              value={reason}
              onChange={(event) => setReason(event.target.value as AdjustmentReason)}
            >
              {ADJUSTMENT_REASONS.map((item) => (
                <option key={item} value={item}>
                  {t(`count.reason.${item}`)}
                </option>
              ))}
            </select>
          </div>
          <div className="flex flex-col gap-1">
            <Label htmlFor={`${ids}-comment`}>{t('adjust.comment')}</Label>
            <Input id={`${ids}-comment`} maxLength={500} value={comment} onChange={(event) => setComment(event.target.value)} />
          </div>
          {surplus && product.trackExpiry && (
            <div className="flex flex-col gap-1">
              <Label htmlFor={`${ids}-expiry`}>{t('adjust.expiry')}</Label>
              <Input id={`${ids}-expiry`} type="date" value={expiryDate} onChange={(event) => setExpiryDate(event.target.value)} />
            </div>
          )}
          {needsCost && (
            <div className="flex flex-col gap-1">
              <Label htmlFor={`${ids}-cost`}>{t('adjust.unitCost')}</Label>
              <Input id={`${ids}-cost`} inputMode="decimal" value={unitCost} onChange={(event) => setUnitCost(event.target.value)} />
              <p className="text-xs text-muted-foreground">{t('adjust.unitCostHint')}</p>
            </div>
          )}
          {error && <Alert variant="danger">{error}</Alert>}
          <DialogFooter>
            <Button type="submit" disabled={!valid || diff?.eq(0) || submit.isPending}>
              {t('adjust.submit')}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
