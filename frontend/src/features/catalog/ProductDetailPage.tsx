import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Trash2 } from 'lucide-react'
import { useId, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams, useSearchParams } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerProductView, type ProductView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatMoney, formatPercent } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { cn } from '@/shared/lib/cn'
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
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { AdjustDialog } from './AdjustDialog'
import { BatchesTable } from './BatchesTable'
import { ReplenishmentSettings } from './ReplenishmentSettings'
import { catalogKeys, priceHistoryQuery, productQuery } from './catalogApi'
import { MovementsTable } from './MovementsTable'

type Tab = 'overview' | 'batches' | 'movements' | 'prices' | 'replenishment'

/** P03a. Карточка товара (FR-025): показатели, штрихкоды, история цен (только OWNER, FR-029). */
export function ProductDetailPage() {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  const { isOwner, can } = useAccess()
  const id = Number(useParams().id)
  const valid = Number.isSafeInteger(id) && id > 0
  const query = useQuery({ ...productQuery(id), enabled: valid })
  const [params, setParams] = useSearchParams()
  const requested = params.get('tab')
  const tab: Tab =
    requested === 'batches' || requested === 'movements'
      ? requested
      : isOwner && (requested === 'prices' || requested === 'replenishment')
        ? requested
        : 'overview'

  const back = (
    <Link to="/catalog/products" className="inline-flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline">
      <ArrowLeft className="size-4" aria-hidden="true" />
      {t('detail.back')}
    </Link>
  )
  if (!valid || (query.isError && problemOf(query.error).status === 404)) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert variant="info">{t('detail.notFound')}</Alert>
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
  if (!query.data) {
    return <p className="text-muted-foreground">{tc('loading')}</p>
  }
  const product = query.data
  const canCount = can('stock.count')
  const tabs: { key: Tab; label: string }[] = [
    { key: 'overview', label: t('detail.tabs.overview') },
    { key: 'batches', label: t('detail.tabs.batches') },
    { key: 'movements', label: t('detail.tabs.movements') },
    ...(isOwner
      ? [
          { key: 'prices' as const, label: t('detail.tabs.prices') },
          { key: 'replenishment' as const, label: t('detail.tabs.replenishment') },
        ]
      : []),
  ]

  return (
    <div className="flex flex-col gap-4">
      {back}
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex flex-col gap-1">
          <h1 className="text-2xl font-semibold">{product.name}</h1>
          <p className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
            <span className="font-mono">{t('products.code', { code: product.code })}</span>
            {product.category && <span>· {product.category.name}</span>}
            {!product.active && <Badge>{t('products.archivedBadge')}</Badge>}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {product.active && canCount && <AdjustDialog product={product} />}
          {isOwner && <OwnerActions product={product} />}
        </div>
      </header>

      <dl className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6">
        <Metric label={t('detail.price')} value={formatMoney(product.retailPrice)} />
        <Metric label={t('detail.onHand')} value={`${formatQuantityNumber(product.qtyOnHand, product.unit)} ${tc(`units.${product.unit}`)}`} />
        <Metric label={t('detail.available')} value={`${formatQuantityNumber(product.available, product.unit)} ${tc(`units.${product.unit}`)}`} />
        {isOwnerProductView(product) && (
          <>
            <Metric label={t('detail.avgCost')} value={product.avgCost ? formatMoney(product.avgCost) : null} />
            <Metric
              label={t('detail.lastPurchasePrice')}
              value={product.lastPurchasePrice ? formatMoney(product.lastPurchasePrice) : null}
            />
            <Metric label={t('detail.markup')} value={product.markupPct ? formatPercent(product.markupPct) : null} />
          </>
        )}
      </dl>

      <div role="tablist" aria-label={t('detail.tabs.label')} className="flex gap-1 overflow-x-auto border-b">
          {tabs.map((item) => (
            <button
              key={item.key}
              type="button"
              role="tab"
              aria-selected={tab === item.key}
              className={cn(
                '-mb-px border-b-2 px-3 py-2 text-sm font-medium',
                tab === item.key ? 'border-primary text-primary' : 'border-transparent text-muted-foreground hover:text-foreground',
              )}
              onClick={() => setParams(item.key === 'overview' ? {} : { tab: item.key }, { replace: true })}
            >
              {item.label}
            </button>
          ))}
        </div>
      {tab === 'overview' && <Overview product={product} canEdit={isOwner && product.active} />}
      {tab === 'batches' && <BatchesTable productId={product.id} unit={product.unit} />}
      {tab === 'movements' && <MovementsTable productId={product.id} />}
      {tab === 'prices' && <PriceHistory id={product.id} />}
      {tab === 'replenishment' && <ReplenishmentSettings productId={product.id} canEdit={product.active} />}
    </div>
  )
}

function Metric({ label, value }: { label: string; value: string | null }) {
  const { t } = useTranslation('catalog')
  return (
    <Card>
      <CardContent className="flex flex-col gap-1 pt-4">
        <dt className="text-xs text-muted-foreground">{label}</dt>
        <dd className={cn('tabular-nums', value ? 'text-lg font-semibold' : 'text-sm text-muted-foreground')}>
          {value ?? t('detail.noPurchases')}
        </dd>
      </CardContent>
    </Card>
  )
}

function useProductUpdate(id: number) {
  const queryClient = useQueryClient()
  return (updated: ProductView) => {
    queryClient.setQueryData(catalogKeys.product(id), updated)
    void queryClient.invalidateQueries({ queryKey: catalogKeys.products })
  }
}

function OwnerActions({ product }: { product: ProductView }) {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  const apply = useProductUpdate(product.id)
  const status = useMutation({
    mutationFn: () =>
      product.active
        ? call<ProductView>(api.POST('/api/v1/products/{id}/archive', { params: { path: { id: product.id } } }))
        : call<ProductView>(api.POST('/api/v1/products/{id}/restore', { params: { path: { id: product.id } } })),
    onSuccess: (updated) => {
      apply(updated)
      toast.success(updated.active ? t('detail.restored') : t('detail.archived'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  return (
    <div className="flex flex-wrap gap-2">
      {product.active && (
        <Button asChild>
          <Link to={`/catalog/products/${product.id}/edit`}>{t('detail.edit')}</Link>
        </Button>
      )}
      {product.active ? (
        <AlertDialog>
          <AlertDialogTrigger asChild>
            <Button variant="outline">{t('detail.archive')}</Button>
          </AlertDialogTrigger>
          <AlertDialogContent>
            <AlertDialogTitle>{t('detail.archiveTitle')}</AlertDialogTitle>
            <AlertDialogDescription>{t('detail.archiveDescription')}</AlertDialogDescription>
            <AlertDialogFooter>
              <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
              <AlertDialogAction onClick={() => status.mutate()}>{t('detail.archive')}</AlertDialogAction>
            </AlertDialogFooter>
          </AlertDialogContent>
        </AlertDialog>
      ) : (
        <Button variant="outline" disabled={status.isPending} onClick={() => status.mutate()}>
          {t('detail.restore')}
        </Button>
      )}
    </div>
  )
}

function Overview({ product, canEdit }: { product: ProductView; canEdit: boolean }) {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  return (
    <div className="grid gap-4 md:grid-cols-2">
      <Card>
        <CardContent className="pt-4">
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
            <Row label={t('detail.unit')}>{tc(`units.${product.unit}`)}</Row>
            <Row label={t('detail.trackExpiry')}>{product.trackExpiry ? t('products.yes') : t('products.no')}</Row>
            <Row label={t('detail.shelfLife')}>
              {product.shelfLifeDays !== null ? t('detail.shelfLifeDays', { count: product.shelfLifeDays }) : tc('dash')}
            </Row>
            <Row label={t('detail.posFavorite')}>
              {product.posFavorite
                ? t('detail.posFavoriteOn', { order: product.posSortOrder ?? tc('dash') })
                : t('products.no')}
            </Row>
          </dl>
          {canEdit && <FavoriteEditor product={product} />}
        </CardContent>
      </Card>
      <Barcodes product={product} canEdit={canEdit} />
    </div>
  )
}

/** Кнопка избранного на кассе (D-046): до 24 товаров, порядок 1–24 задаёт OWNER. */
function FavoriteEditor({ product }: { product: ProductView }) {
  const { t } = useTranslation('catalog')
  const inputId = useId()
  const [order, setOrder] = useState(product.posSortOrder ? String(product.posSortOrder) : '')
  const apply = useProductUpdate(product.id)
  const save = useMutation({
    mutationFn: (favorite: boolean) =>
      call<ProductView>(
        api.PUT('/api/v1/products/{id}/favorite', {
          params: { path: { id: product.id } },
          body: { favorite, ...(favorite && order.trim() ? { sortOrder: Number(order.trim()) } : {}) },
        }),
      ),
    onSuccess: (updated, favorite) => {
      apply(updated)
      toast.success(favorite ? t('detail.favoriteSaved') : t('detail.favoriteRemoved'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  return (
    <div className="mt-4 flex flex-wrap items-end gap-2 border-t pt-4">
      <div className="flex flex-col gap-1.5">
        <Label htmlFor={inputId}>{t('detail.posSortOrder')}</Label>
        <Input id={inputId} inputMode="numeric" className="w-24" value={order} onChange={(event) => setOrder(event.target.value)} />
      </div>
      <Button variant="outline" disabled={save.isPending} onClick={() => save.mutate(true)}>
        {product.posFavorite ? t('detail.favoriteUpdate') : t('detail.favoriteAdd')}
      </Button>
      {product.posFavorite && (
        <Button variant="ghost" disabled={save.isPending} onClick={() => save.mutate(false)}>
          {t('detail.favoriteRemove')}
        </Button>
      )}
    </div>
  )
}

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-muted-foreground">{label}</dt>
      <dd>{children}</dd>
    </>
  )
}

/** Штрихкоды (FR-033–FR-036): добавить, сгенерировать внутренний EAN-13, удалить. */
function Barcodes({ product, canEdit }: { product: ProductView; canEdit: boolean }) {
  const { t } = useTranslation('catalog')
  const inputId = useId()
  const [barcode, setBarcode] = useState('')
  const apply = useProductUpdate(product.id)
  const path = { params: { path: { id: product.id } } }
  const add = useMutation({
    mutationFn: (value: string) => call<ProductView>(api.POST('/api/v1/products/{id}/barcodes', { ...path, body: { barcode: value } })),
    onSuccess: (updated) => {
      apply(updated)
      setBarcode('')
      toast.success(t('detail.barcodeAdded'))
    },
  })
  const generate = useMutation({
    mutationFn: () => call<ProductView>(api.POST('/api/v1/products/{id}/barcodes/generate', path)),
    onSuccess: (updated) => {
      apply(updated)
      toast.success(t('detail.barcodeAdded'))
    },
  })
  const remove = useMutation({
    mutationFn: (barcodeId: number) =>
      call<ProductView>(
        api.DELETE('/api/v1/products/{id}/barcodes/{barcodeId}', { params: { path: { id: product.id, barcodeId } } }),
      ),
    onSuccess: (updated) => {
      apply(updated)
      toast.success(t('detail.barcodeRemoved'))
    },
  })
  const failed = add.error ?? generate.error ?? remove.error
  const problem = failed ? problemOf(failed) : null
  const fieldProblem = problem?.errors?.[0]

  return (
    <Card>
      <CardContent className="flex flex-col gap-3 pt-4">
        <h2 className="font-medium">{t('detail.barcodes')}</h2>
        {product.barcodes.length === 0 && <p className="text-sm text-muted-foreground">{t('detail.noBarcodes')}</p>}
        <ul className="flex flex-col gap-1">
          {product.barcodes.map((item) => (
            <li key={item.id} className="flex items-center justify-between gap-2">
              <span className="font-mono">{item.barcode}</span>
              {canEdit && (
                <Button
                  variant="ghost"
                  size="icon"
                  aria-label={t('detail.removeBarcode', { barcode: item.barcode })}
                  disabled={remove.isPending}
                  onClick={() => remove.mutate(item.id)}
                >
                  <Trash2 aria-hidden="true" />
                </Button>
              )}
            </li>
          ))}
        </ul>
        {problem && (
          <Alert variant="danger">
            {fieldProblem ? problemText({ ...problem, code: fieldProblem.code, ...(fieldProblem.params ? { params: fieldProblem.params } : {}) }) : problemText(problem)}
          </Alert>
        )}
        {canEdit && (
          <form
            className="flex flex-wrap items-end gap-2"
            onSubmit={(event) => {
              event.preventDefault()
              if (barcode.trim()) add.mutate(barcode.trim())
            }}
          >
            <div className="flex min-w-40 flex-1 flex-col gap-1.5">
              <Label htmlFor={inputId}>{t('detail.barcodeLabel')}</Label>
              <Input
                id={inputId}
                className="font-mono"
                autoComplete="off"
                spellCheck={false}
                value={barcode}
                maxLength={32}
                onChange={(event) => setBarcode(event.target.value)}
              />
            </div>
            <Button type="submit" disabled={add.isPending || !barcode.trim()}>
              {t('detail.addBarcode')}
            </Button>
            <Button type="button" variant="outline" disabled={generate.isPending} onClick={() => generate.mutate()}>
              {t('detail.generateBarcode')}
            </Button>
          </form>
        )}
      </CardContent>
    </Card>
  )
}

function PriceHistory({ id }: { id: number }) {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  const query = useQuery(priceHistoryQuery(id))
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  if (!query.data) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.data.length === 0) return <Alert variant="info">{t('detail.priceHistoryEmpty')}</Alert>
  return (
    <Card>
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>{t('detail.changedAt')}</TableHead>
            <TableHead className="text-right">{t('detail.oldPrice')}</TableHead>
            <TableHead className="text-right">{t('detail.newPrice')}</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {query.data.map((change) => (
            <TableRow key={`${change.changedAt}-${change.newPrice}`}>
              <TableCell className="tabular-nums">{formatInstant(change.changedAt)}</TableCell>
              <TableCell className="text-right tabular-nums">
                {change.oldPrice ? formatMoney(change.oldPrice) : t('detail.initialPrice')}
              </TableCell>
              <TableCell className="text-right tabular-nums">{formatMoney(change.newPrice)}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Card>
  )
}
