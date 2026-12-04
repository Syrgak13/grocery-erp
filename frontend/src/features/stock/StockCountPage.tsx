import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { api } from '@/shared/api/client'
import { ApiError, call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import {
  ADJUSTMENT_REASONS,
  isOwnerStockCountView,
  type AdjustmentReason,
  type ProductPage,
  type StaleLine,
  type StockCountEntry,
  type StockCountOwnerLine,
  type StockCountStaffLine,
  type StockCountView,
} from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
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
import { PageHeader } from '@/shared/ui/page-header'
import { Switch } from '@/shared/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { stockCountQuery, stockKeys } from './stockApi'

type Draft = { countedQty: string; reason: AdjustmentReason | null; comment: string; expiryDate: string; unitCost: string }
const QTY = /^\d+([.,]\d{1,3})?$/
const cellSelect = 'h-9 rounded-md border border-input bg-card px-2 text-sm'

function toDecimal(text: string): string | null {
  const trimmed = text.trim()
  return QTY.test(trimmed) ? trimmed.replace(',', '.') : null
}

/** Инвентаризация: ввод факта с поиском и сканером, проведение с показом «изменилось во время пересчёта» (AC-ADJ-04). */
export function StockCountPage() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const id = Number(useParams().id)
  const query = useQuery(stockCountQuery(id))
  const count = query.data

  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError || !count) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>

  const title = count.number !== null ? `${t('counts.title')} ${t('counts.number', { number: count.number })}` : t('counts.draftNumber')
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={title}
        description={`${t(`counts.scope.${count.scopeType}`)} · ${formatInstant(count.postedAt ?? count.createdAt)} · ${t('counts.progress', {
          counted: count.countedCount,
          total: count.lineCount,
        })}`}
        actions={
          <Button asChild variant="outline">
            <Link to="/stock-counts">{t('counts.back')}</Link>
          </Button>
        }
      />
      {count.status === 'DRAFT' ? <DraftCount key={count.version} count={count} /> : <PostedCount count={count} />}
    </div>
  )
}

function PostedCount({ count }: { count: StockCountView }) {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  return (
    <>
      <div className="flex flex-wrap items-center gap-2">
        <Badge variant="success">{t('counts.status.POSTED')}</Badge>
        {isOwnerStockCountView(count) && count.shortageCost !== null && count.surplusCost !== null && (
          <span className="font-medium tabular-nums">
            {t('count.totals', { shortage: formatMoney(count.shortageCost), surplus: formatMoney(count.surplusCost) })}
          </span>
        )}
      </div>
      <Card className="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('count.columns.product')}</TableHead>
              <TableHead className="text-right">{t('count.columns.book')}</TableHead>
              <TableHead className="text-right">{t('count.columns.counted')}</TableHead>
              <TableHead className="text-right">{t('count.columns.diff')}</TableHead>
              <TableHead>{t('count.columns.reason')}</TableHead>
              {isOwnerStockCountView(count) && <TableHead className="text-right">{t('writeOffs.columns.cost')}</TableHead>}
            </TableRow>
          </TableHeader>
          <TableBody>
            {count.lines
              .filter((line) => line.countedQty !== null)
              .map((line) => (
                <TableRow key={line.productId}>
                  <TableCell>
                    {line.productName}
                    {line.changedDuringCount && (
                      <Badge variant="warning" className="ml-2">
                        {t('count.changed')}
                      </Badge>
                    )}
                  </TableCell>
                  <TableCell className="text-right tabular-nums">{line.qtyAtPosting ? formatQuantityNumber(line.qtyAtPosting, line.unit) : tc('dash')}</TableCell>
                  <TableCell className="text-right tabular-nums">{line.countedQty ? formatQuantityNumber(line.countedQty, line.unit) : tc('dash')}</TableCell>
                  <TableCell className="text-right font-medium tabular-nums">{line.diffQty ? formatQuantityNumber(line.diffQty, line.unit) : tc('dash')}</TableCell>
                  <TableCell>{line.reason ? t(`count.reason.${line.reason}`) : tc('dash')}</TableCell>
                  {isOwnerStockCountView(count) && <TableCell className="text-right tabular-nums">{(line as StockCountOwnerLine).costAmount ? formatMoney((line as StockCountOwnerLine).costAmount as string) : tc('dash')}</TableCell>}
                </TableRow>
              ))}
          </TableBody>
        </Table>
      </Card>
    </>
  )
}

function initialDraft(line: StockCountStaffLine): Draft {
  return {
    countedQty: line.countedQty ? new Big(line.countedQty).toString() : '',
    reason: line.reason,
    comment: line.comment ?? '',
    expiryDate: line.expiryDate ?? '',
    unitCost: 'enteredUnitCost' in line && typeof line.enteredUnitCost === 'string' ? line.enteredUnitCost : '',
  }
}

function DraftCount({ count }: { count: StockCountView }) {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [drafts, setDrafts] = useState<Record<number, Draft>>(() =>
    Object.fromEntries(count.lines.map((line) => [line.productId, initialDraft(line)])),
  )
  const [dirty, setDirty] = useState<Set<number>>(new Set())
  const [filter, setFilter] = useState('')
  const [onlyUncounted, setOnlyUncounted] = useState(false)
  const [stale, setStale] = useState<StaleLine[] | null>(null)
  const postKey = useRef(crypto.randomUUID())
  const inputs = useRef(new Map<number, HTMLInputElement>())

  const visible = useMemo(() => {
    const term = filter.trim().toLowerCase()
    return count.lines.filter(
      (line) =>
        (!term || line.productName.toLowerCase().includes(term)) && (!onlyUncounted || (drafts[line.productId]?.countedQty ?? '') === ''),
    )
  }, [count.lines, filter, onlyUncounted, drafts])

  const update = (productId: number, patch: Partial<Draft>) => {
    setDrafts((current) => ({ ...current, [productId]: { ...(current[productId] as Draft), ...patch } }))
    setDirty((current) => new Set(current).add(productId))
  }

  const entries = (): StockCountEntry[] =>
    [...dirty].map((productId) => {
      const draft = drafts[productId] as Draft
      const counted = toDecimal(draft.countedQty)
      const entry: StockCountEntry = {
        productId,
        countedQty: counted,
        unitCost: isOwner && draft.unitCost.trim() ? draft.unitCost.trim().replace(',', '.') : null,
      }
      if (draft.reason) entry.reason = draft.reason
      if (draft.comment.trim()) entry.comment = draft.comment.trim()
      if (draft.expiryDate) entry.expiryDate = draft.expiryDate
      return entry
    })

  const save = useMutation({
    mutationFn: async () => {
      const lines = entries()
      let result: StockCountView | null = null
      for (let i = 0; i < lines.length; i += 500) {
        result = await call<StockCountView>(
          api.PUT('/api/v1/stock-counts/{id}/lines', { params: { path: { id: count.id } }, body: { lines: lines.slice(i, i + 500) } }),
        )
      }
      return result
    },
    onSuccess: () => setDirty(new Set()),
  })

  const post = useMutation({
    mutationFn: async (confirmChanged: boolean) => {
      if (dirty.size > 0) {
        await save.mutateAsync()
      }
      return call<StockCountView>(
        api.POST('/api/v1/stock-counts/{id}/post', {
          params: { path: { id: count.id }, header: { 'Idempotency-Key': postKey.current } },
          body: { confirmChanged },
        }),
      )
    },
    onSuccess: (posted) => {
      queryClient.setQueryData(stockKeys.count(posted.id), posted)
      void queryClient.invalidateQueries({ queryKey: stockKeys.counts })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      setStale(null)
      toast.success(t('count.posted'))
    },
    onError: (error) => {
      postKey.current = crypto.randomUUID()
      const problem = problemOf(error)
      if (problem.code === 'COUNT_STALE' && Array.isArray(problem.params?.['lines'])) {
        setStale(problem.params['lines'] as StaleLine[])
        return
      }
      toast.error(problemText(problem))
    },
  })

  const remove = useMutation({
    mutationFn: () => call<undefined>(api.DELETE('/api/v1/stock-counts/{id}', { params: { path: { id: count.id } } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: stockKeys.counts })
      toast.success(t('count.deleted'))
      void navigate('/stock-counts')
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  // Сканер: Enter ищет товар по коду или штрихкоду и переводит фокус на его строку
  const scan = async () => {
    const q = filter.trim()
    if (!q) return
    try {
      const page = await call<ProductPage>(api.GET('/api/v1/products', { params: { query: { q, page: 0, size: 2 } } }))
      const found = page.items.length === 1 ? page.items[0] : undefined
      const input = found ? inputs.current.get(found.id) : undefined
      if (found && input) {
        setFilter(found.name)
        requestAnimationFrame(() => inputs.current.get(found.id)?.focus())
        return
      }
    } catch (error) {
      if (!(error instanceof ApiError)) throw error
    }
    toast.error(t('count.notFound', { q }))
  }

  return (
    <>
      <div className="flex flex-wrap items-end gap-4">
        <div className="flex min-w-64 flex-col gap-1.5">
          <Label htmlFor="count-search">{t('count.search')}</Label>
          <Input
            id="count-search"
            type="search"
            autoComplete="off"
            placeholder={t('count.searchPlaceholder')}
            value={filter}
            onChange={(event) => setFilter(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') {
                event.preventDefault()
                void scan()
              }
            }}
          />
        </div>
        <div className="flex items-center gap-2 pb-2">
          <Switch id="only-uncounted" checked={onlyUncounted} onCheckedChange={setOnlyUncounted} />
          <Label htmlFor="only-uncounted">{t('count.onlyUncounted')}</Label>
        </div>
        <div className="ml-auto flex flex-wrap gap-2">
          <AlertDialog>
            <AlertDialogTrigger asChild>
              <Button variant="outline">{t('count.delete')}</Button>
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogTitle>{t('count.deleteTitle')}</AlertDialogTitle>
              <AlertDialogDescription>{t('count.deleteDescription')}</AlertDialogDescription>
              <AlertDialogFooter>
                <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
                <AlertDialogAction onClick={() => remove.mutate()}>{t('count.delete')}</AlertDialogAction>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
          <Button
            variant="outline"
            disabled={dirty.size === 0 || save.isPending}
            onClick={() =>
              save.mutate(undefined, {
                onSuccess: () => toast.success(t('count.saved')),
                onError: (error) => toast.error(problemText(problemOf(error))),
              })
            }
          >
            {t('count.save')}
          </Button>
          <Button disabled={post.isPending} onClick={() => post.mutate(false)}>
            {t('count.post')}
          </Button>
        </div>
      </div>
      {dirty.size > 0 && <p className="text-sm text-muted-foreground">{t('count.unsaved')}</p>}
      <Card className="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('count.columns.product')}</TableHead>
              <TableHead className="text-right">{t('count.columns.book')}</TableHead>
              <TableHead>{t('count.columns.counted')}</TableHead>
              <TableHead className="text-right">{t('count.columns.diff')}</TableHead>
              <TableHead>{t('count.columns.reason')}</TableHead>
              <TableHead>{t('count.columns.comment')}</TableHead>
              <TableHead>{t('count.columns.expiry')}</TableHead>
              {isOwner && <TableHead>{t('count.columns.unitCost')}</TableHead>}
            </TableRow>
          </TableHeader>
          <TableBody>
            {visible.map((line) => {
              const draft = drafts[line.productId] as Draft
              const counted = toDecimal(draft.countedQty)
              const book = line.bookQty ?? '0'
              const diff = counted !== null ? new Big(counted).minus(book) : null
              const label = `${t('count.columns.counted')}: ${line.productName}`
              return (
                <TableRow key={line.productId}>
                  <TableCell>{line.productName}</TableCell>
                  <TableCell className="text-right tabular-nums">
                    {formatQuantityNumber(book, line.unit)} {tc(`units.${line.unit}`)}
                  </TableCell>
                  <TableCell>
                    <Input
                      ref={(element) => {
                        if (element) inputs.current.set(line.productId, element)
                        else inputs.current.delete(line.productId)
                      }}
                      aria-label={label}
                      aria-invalid={draft.countedQty !== '' && counted === null ? true : undefined}
                      className="h-9 w-28"
                      inputMode="decimal"
                      value={draft.countedQty}
                      onChange={(event) => update(line.productId, { countedQty: event.target.value })}
                    />
                  </TableCell>
                  <TableCell className="text-right font-medium tabular-nums">{diff ? formatQuantityNumber(diff, line.unit) : tc('dash')}</TableCell>
                  <TableCell>
                    <select
                      aria-label={`${t('count.columns.reason')}: ${line.productName}`}
                      className={cellSelect}
                      value={draft.reason ?? ''}
                      onChange={(event) => update(line.productId, { reason: (event.target.value || null) as AdjustmentReason | null })}
                    >
                      <option value="">{t('count.reasonNone')}</option>
                      {ADJUSTMENT_REASONS.map((reason) => (
                        <option key={reason} value={reason}>
                          {t(`count.reason.${reason}`)}
                        </option>
                      ))}
                    </select>
                  </TableCell>
                  <TableCell>
                    <Input
                      aria-label={`${t('count.columns.comment')}: ${line.productName}`}
                      className="h-9 w-40"
                      maxLength={500}
                      value={draft.comment}
                      onChange={(event) => update(line.productId, { comment: event.target.value })}
                    />
                  </TableCell>
                  <TableCell>
                    {line.trackExpiry && diff !== null && diff.gt(0) && (
                      <Input
                        aria-label={`${t('count.columns.expiry')}: ${line.productName}`}
                        className="h-9 w-40"
                        type="date"
                        value={draft.expiryDate}
                        onChange={(event) => update(line.productId, { expiryDate: event.target.value })}
                      />
                    )}
                  </TableCell>
                  {isOwner && (
                    <TableCell>
                      {diff !== null && diff.gt(0) && (
                        <Input
                          aria-label={`${t('count.columns.unitCost')}: ${line.productName}`}
                          className="h-9 w-28"
                          inputMode="decimal"
                          value={draft.unitCost}
                          onChange={(event) => update(line.productId, { unitCost: event.target.value })}
                        />
                      )}
                    </TableCell>
                  )}
                </TableRow>
              )
            })}
          </TableBody>
        </Table>
      </Card>
      <AlertDialog open={stale !== null} onOpenChange={(open) => !open && setStale(null)}>
        <AlertDialogContent>
          <AlertDialogTitle>{t('count.staleTitle')}</AlertDialogTitle>
          <AlertDialogDescription>{t('count.staleDescription')}</AlertDialogDescription>
          <ul className="flex list-disc flex-col gap-1 pl-5 text-sm">
            {(stale ?? []).map((line) => {
              const unit = count.lines.find((l) => l.productId === line.productId)?.unit ?? 'PCS'
              return (
                <li key={line.productId}>
                  {t('count.staleLine', {
                    name: line.productName,
                    before: formatQuantityNumber(line.expectedAtEntry, unit),
                    now: formatQuantityNumber(line.current, unit),
                    counted: formatQuantityNumber(line.counted, unit),
                  })}
                </li>
              )
            })}
          </ul>
          <AlertDialogFooter>
            <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => post.mutate(true)}>{t('count.staleConfirm')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
