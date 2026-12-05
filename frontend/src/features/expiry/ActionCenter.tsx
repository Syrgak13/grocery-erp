import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { ExpiryAction, ExpiryActionDone, ExpiryActionItem, RiskBatch } from '@/shared/api/types'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { toast } from '@/shared/ui/toast'
import { actionsQuery, expiryKeys, markAction, setMarkdown, writeOffBatch } from './expiryApi'
import { useQty } from './riskFormat'
import { BatchFlags, ExplanationText, LevelBadge } from './RiskParts'

export const ACTION_ITEM_TEST_ID = 'expiry-action-item'

/**
 * Центр действий (FR-142, FR-143, AC-EXP-03/04): рекомендации с объяснением. «Уценить» и «Списать»
 * проводят те же документы, что и формы Sprint 4–5, и затем отмечают действие со ссылкой;
 * «Вернуть поставщику» — списание с причиной RETURN_TO_SUPPLIER (BR-100, D-063); «Выложить вперёд» — отметка.
 */
export function ActionCenter() {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const query = useQuery(actionsQuery())
  const [open, setOpen] = useState<{ batch: RiskBatch; action: ExpiryAction } | null>(null)
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  if (query.data.items.length === 0) return <p className="text-muted-foreground">{t('emptyActions')}</p>
  return (
    <div className="flex flex-col gap-3">
      {query.data.items.map((item) => (
        <ActionItemCard key={item.batch.batchId} item={item} onAction={(action) => setOpen({ batch: item.batch, action })} />
      ))}
      {open && <ActionDialog batch={open.batch} action={open.action} onClose={() => setOpen(null)} />}
    </div>
  )
}

function ActionItemCard({ item, onAction }: { item: ExpiryActionItem; onAction: (action: ExpiryAction) => void }) {
  const { t } = useTranslation('expiry')
  const qty = useQty()
  const queryClient = useQueryClient()
  const { batch } = item
  const doneActions = new Set(item.done.map((mark) => mark.action))
  const moveFront = useMutation({
    mutationFn: () => markAction({ batchId: batch.batchId, action: 'MOVE_FRONT' }),
    onSuccess: () => {
      toast.success(t('marked'))
      void queryClient.invalidateQueries({ queryKey: expiryKeys.all })
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  return (
    <Card data-testid={ACTION_ITEM_TEST_ID} data-batch={batch.batchId}>
      <CardContent className="flex flex-col gap-3 pt-4">
        <div className="flex flex-wrap items-center gap-2">
          <span className="font-medium">{batch.product.name}</span>
          <span className="text-sm text-muted-foreground">{t('batchNumber', { number: batch.batchNumber })}</span>
          <LevelBadge level={batch.level} />
          <BatchFlags batch={batch} />
          <span className="text-sm text-muted-foreground">
            {formatBusinessDate(batch.expiryDate)} · {t('columns.riskQty')}: {qty(batch.riskQty, batch.product.unit)}
          </span>
        </div>
        <ExplanationText batch={batch} />
        {item.done.length > 0 && (
          <ul className="flex flex-col gap-1 text-sm text-success-fg">
            {item.done.map((mark) => (
              <DoneLine key={mark.id} mark={mark} />
            ))}
          </ul>
        )}
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-sm text-muted-foreground">{t('recommended')}</span>
          {item.availableActions.map((action) => (
            <Button
              key={action}
              size="sm"
              variant={doneActions.has(action) ? 'outline' : action === 'WRITE_OFF' ? 'destructive' : 'default'}
              disabled={doneActions.has(action) || (action === 'MOVE_FRONT' && moveFront.isPending)}
              onClick={() => (action === 'MOVE_FRONT' ? moveFront.mutate() : onAction(action))}
            >
              {t(`action.${action}`)}
            </Button>
          ))}
        </div>
      </CardContent>
    </Card>
  )
}

function DoneLine({ mark }: { mark: ExpiryActionDone }) {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const doc = mark.linkedDocId !== null ? ` (${t('doneDoc', { id: mark.linkedDocId })})` : ''
  return (
    <li>
      {t('done', { action: t(`action.${mark.action}`), who: mark.doneBy.fullName ?? tc('dash'), when: formatInstant(mark.doneAt) })}
      {doc}
      {mark.comment && ` — ${mark.comment}`}
    </li>
  )
}

/** Диалог уценки, списания или возврата поставщику (списание с причиной RETURN_TO_SUPPLIER). */
function ActionDialog({ batch, action, onClose }: { batch: RiskBatch; action: ExpiryAction; onClose: () => void }) {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const qty = useQty()
  const queryClient = useQueryClient()
  const inputId = useId()
  const key = useRef(crypto.randomUUID())
  // Списание уже проведено, а отметка не удалась: повтор только отмечает, второй документ не создаётся
  const writtenOff = useRef<number | null>(null)
  const [value, setValue] = useState('')
  const writesOff = action === 'WRITE_OFF' || action === 'RETURN_TO_SUPPLIER'
  const reason = action === 'RETURN_TO_SUPPLIER' ? 'RETURN_TO_SUPPLIER' : batch.level === 'EXPIRED' ? 'EXPIRED' : 'SPOILED'
  const priceValid = /^\d+([.,]\d{1,2})?$/.test(value.trim()) && new Big(value.trim().replace(',', '.') || '0').gt(0)

  const run = useMutation({
    mutationFn: async () => {
      if (action === 'MARKDOWN') {
        await setMarkdown(batch.batchId, value.trim().replace(',', '.'))
        return markAction({ batchId: batch.batchId, action })
      }
      writtenOff.current ??= (await writeOffBatch(batch.batchId, batch.qtyOnHand, reason, key.current)).id
      return markAction({
        batchId: batch.batchId,
        action,
        linkedDocType: 'WRITE_OFF',
        linkedDocId: writtenOff.current,
        ...(value.trim() ? { comment: value.trim() } : {}),
      })
    },
    onSuccess: () => {
      toast.success(t('marked'))
      void queryClient.invalidateQueries({ queryKey: expiryKeys.all })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      onClose()
    },
    onError: (error) => {
      key.current = crypto.randomUUID()
      toast.error(problemText(problemOf(error)))
    },
  })

  const title =
    action === 'MARKDOWN'
      ? t('dialog.markdownTitle', { number: batch.batchNumber })
      : action === 'WRITE_OFF'
        ? t('dialog.writeOffTitle', { number: batch.batchNumber })
        : t('dialog.returnTitle', { number: batch.batchNumber })
  const description =
    action === 'MARKDOWN'
      ? t('dialog.markdownDescription')
      : action === 'WRITE_OFF'
        ? t('dialog.writeOffDescription', { qty: qty(batch.qtyOnHand, batch.product.unit), reason: t(`dialog.reason${reason}`) })
        : t('dialog.returnDescription', { qty: qty(batch.qtyOnHand, batch.product.unit) })
  const disabled = run.isPending || (action === 'MARKDOWN' && !priceValid)

  return (
    <Dialog open onOpenChange={(next) => !next && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          <DialogDescription>{description}</DialogDescription>
        </DialogHeader>
        <p className="text-sm font-medium">{batch.product.name}</p>
        {action !== 'WRITE_OFF' && (
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={inputId}>{action === 'MARKDOWN' ? t('dialog.price') : t('dialog.comment')}</Label>
            <Input
              id={inputId}
              inputMode={action === 'MARKDOWN' ? 'decimal' : 'text'}
              maxLength={action === 'MARKDOWN' ? 14 : 500}
              value={value}
              onChange={(event) => setValue(event.target.value)}
            />
          </div>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            {tc('actions.cancel')}
          </Button>
          <Button variant={writesOff ? 'destructive' : 'default'} disabled={disabled} onClick={() => run.mutate()}>
            {t('dialog.confirm')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
