import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import { isOwnerBatchView, type BatchView, type Unit } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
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
import { Card } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { Switch } from '@/shared/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { batchesQuery } from './inventoryApi'

/**
 * Партии товара (FR-061, FR-062): по умолчанию только с остатком, в порядке FEFO.
 * Закупочная цена — только в ответе для OWNER (AC-BATCH-06); изменить партию напрямую нельзя (FR-066).
 * OWNER может заблокировать партию: она перестаёт входить в «доступно» (FR-063).
 */
export function BatchesTable({ productId, unit }: { productId: number; unit: Unit }) {
  const { t } = useTranslation('inventory')
  const { t: tc } = useTranslation()
  const switchId = useId()
  const [all, setAll] = useState(false)
  const query = useQuery(batchesQuery(productId, all))
  const batches = query.data ?? []
  const owner = batches.some(isOwnerBatchView)
  const { isOwner } = useAccess()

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
                <TableHead className="text-right">{t('batches.columns.markdown')}</TableHead>
                <TableHead>{t('batches.columns.status')}</TableHead>
                {isOwner && <TableHead className="sr-only">{tc('actions.label')}</TableHead>}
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
                  <TableCell className="text-right tabular-nums">{batch.markdownPrice ? formatMoney(batch.markdownPrice) : tc('dash')}</TableCell>
                  <TableCell>{t(`batches.status.${batch.status}`)}</TableCell>
                  {isOwner && (
                    <TableCell className="text-right">
                      <div className="flex justify-end gap-2">
                        <MarkdownAction batch={batch} />
                        <BlockAction batch={batch} />
                      </div>
                    </TableCell>
                  )}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
    </div>
  )
}

/** Уценка партии (FR-064): цена ниже розничной, FEFO продаёт партию по ней автоматически (FR-105). */
function MarkdownAction({ batch }: { batch: BatchView }) {
  const { t } = useTranslation('inventory')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const inputId = useId()
  const [open, setOpen] = useState(false)
  const [price, setPrice] = useState('')
  const change = useMutation({
    mutationFn: (set: boolean) =>
      set
        ? call(api.PUT('/api/v1/batches/{id}/markdown', { params: { path: { id: batch.id } }, body: { price: price.trim().replace(',', '.') } }))
        : call(api.DELETE('/api/v1/batches/{id}/markdown', { params: { path: { id: batch.id } } })),
    onSuccess: (_, set) => {
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(set ? t('markdown.set') : t('markdown.cleared'))
      setOpen(false)
      setPrice('')
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  if (batch.status === 'DEPLETED') return null
  if (batch.markdownPrice) {
    return (
      <Button size="sm" variant="outline" disabled={change.isPending} onClick={() => change.mutate(false)}>
        {t('markdown.clear')}
      </Button>
    )
  }
  return (
    <AlertDialog open={open} onOpenChange={setOpen}>
      <AlertDialogTrigger asChild>
        <Button size="sm" variant="outline">
          {t('markdown.action')}
        </Button>
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogTitle>{t('markdown.title', { number: batch.number })}</AlertDialogTitle>
        <AlertDialogDescription>{t('markdown.description')}</AlertDialogDescription>
        <Label htmlFor={inputId}>{t('markdown.price')}</Label>
        <Input id={inputId} inputMode="decimal" value={price} onChange={(event) => setPrice(event.target.value)} />
        <AlertDialogFooter>
          <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
          <Button disabled={!price.trim() || change.isPending} onClick={() => change.mutate(true)}>
            {t('markdown.confirm')}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}

function BlockAction({ batch }: { batch: BatchView }) {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const [reason, setReason] = useState('')
  const change = useMutation({
    mutationFn: (block: boolean) =>
      block
        ? call(api.POST('/api/v1/batches/{id}/block', { params: { path: { id: batch.id } }, body: reason.trim() ? { reason: reason.trim() } : {} }))
        : call(api.POST('/api/v1/batches/{id}/unblock', { params: { path: { id: batch.id } } })),
    onSuccess: (_, block) => {
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      toast.success(block ? t('block.blocked') : t('block.unblocked'))
      setReason('')
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  if (batch.status === 'BLOCKED') {
    return (
      <Button size="sm" variant="outline" disabled={change.isPending} onClick={() => change.mutate(false)}>
        {t('block.unblock')}
      </Button>
    )
  }
  if (batch.status !== 'ACTIVE') return null
  return (
    <AlertDialog>
      <AlertDialogTrigger asChild>
        <Button size="sm" variant="outline" disabled={change.isPending}>
          {t('block.block')}
        </Button>
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogTitle>{t('block.title', { number: batch.number })}</AlertDialogTitle>
        <AlertDialogDescription>{t('block.description')}</AlertDialogDescription>
        <Label htmlFor={`block-${batch.id}`}>{t('block.reason')}</Label>
        <Input id={`block-${batch.id}`} maxLength={200} value={reason} onChange={(event) => setReason(event.target.value)} />
        <AlertDialogFooter>
          <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
          <AlertDialogAction onClick={() => change.mutate(true)}>{t('block.confirm')}</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
