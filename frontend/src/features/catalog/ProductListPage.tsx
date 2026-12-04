import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useDeferredValue, useId } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerProductView, type ProductView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatMoney, formatPercent } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Switch } from '@/shared/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { categoriesQuery, productsQuery, type ProductFilters } from './catalogApi'
import { categoryOptions } from './categoryTree'

/** Фильтры живут в адресе: ссылка «Товары категории» с P04 открывает список уже отфильтрованным. */
function readFilters(params: URLSearchParams): ProductFilters {
  const categoryId = Number(params.get('categoryId'))
  const page = Number(params.get('page'))
  return {
    q: params.get('q') ?? '',
    categoryId: Number.isSafeInteger(categoryId) && categoryId > 0 ? categoryId : null,
    trackExpiry: params.get('trackExpiry') === 'true',
    archived: params.get('archived') === 'true',
    lowStock: params.get('lowStock') === 'true',
    page: Number.isSafeInteger(page) && page > 0 ? page : 0,
  }
}

/** P03. Список товаров (FR-024, FR-025, FR-038): поиск по названию, коду и штрихкоду; разные колонки для ролей. */
export function ProductListPage() {
  const { t } = useTranslation('catalog')
  const { t: tStock } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const ids = { search: useId(), category: useId(), expiry: useId(), archived: useId(), lowStock: useId() }
  const [params, setParams] = useSearchParams()
  const filters = readFilters(params)
  const deferred = useDeferredValue(filters)
  const list = useQuery(productsQuery(deferred))
  const categories = useQuery(categoriesQuery)

  const update = (patch: Partial<ProductFilters>) => {
    const next = { ...filters, page: 0, ...patch }
    const search = new URLSearchParams()
    if (next.q) search.set('q', next.q)
    if (next.categoryId !== null) search.set('categoryId', String(next.categoryId))
    if (next.trackExpiry) search.set('trackExpiry', 'true')
    if (next.archived) search.set('archived', 'true')
    if (next.lowStock) search.set('lowStock', 'true')
    if (next.page > 0) search.set('page', String(next.page))
    setParams(search, { replace: true })
  }
  const filtered = filters.q !== '' || filters.categoryId !== null || filters.trackExpiry || filters.archived || filters.lowStock

  const data = list.data
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('products.title')}
        description={data ? t('products.total', { count: data.totalItems }) : undefined}
        actions={
          isOwner && (
            <div className="flex flex-wrap gap-2">
              <Button asChild variant="outline">
                <Link to="/catalog/import">{tStock('import.open')}</Link>
              </Button>
              <Button asChild>
                <Link to="/catalog/products/new">
                  <Plus aria-hidden="true" />
                  {t('products.add')}
                </Link>
              </Button>
            </div>
          )
        }
      />
      <Card>
        <CardContent className="grid gap-3 pt-4 md:grid-cols-[2fr_1fr_auto_auto_auto] md:items-end">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={ids.search}>{t('products.searchLabel')}</Label>
            <Input
              id={ids.search}
              type="search"
              placeholder={t('products.searchPlaceholder')}
              value={filters.q}
              onChange={(event) => update({ q: event.target.value })}
            />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={ids.category}>{t('products.categoryFilter')}</Label>
            <select
              id={ids.category}
              className="h-10 rounded-md border border-input bg-card px-3 text-sm"
              value={filters.categoryId ?? ''}
              onChange={(event) => update({ categoryId: event.target.value ? Number(event.target.value) : null })}
            >
              <option value="">{t('products.allCategories')}</option>
              {categoryOptions(categories.data ?? []).map((option) => (
                <option key={option.id} value={option.id}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
          <div className="flex items-center gap-2">
            <Switch id={ids.expiry} checked={filters.trackExpiry} onCheckedChange={(value) => update({ trackExpiry: value })} />
            <Label htmlFor={ids.expiry}>{t('products.trackExpiryOnly')}</Label>
          </div>
          <div className="flex items-center gap-2">
            <Switch id={ids.lowStock} checked={filters.lowStock} onCheckedChange={(value) => update({ lowStock: value })} />
            <Label htmlFor={ids.lowStock}>{t('products.lowStockOnly')}</Label>
          </div>
          <div className="flex items-center gap-2">
            <Switch id={ids.archived} checked={filters.archived} onCheckedChange={(value) => update({ archived: value })} />
            <Label htmlFor={ids.archived}>{t('products.archived')}</Label>
          </div>
        </CardContent>
      </Card>
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('products.loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {data && data.items.length === 0 && (
        <Alert variant="info" className="flex flex-wrap items-center gap-2">
          {filtered ? t('products.notFound') : isOwner ? t('products.emptyOwner') : t('products.emptyStaff')}
          {filtered && (
            <Button variant="link" size="sm" onClick={() => setParams(new URLSearchParams(), { replace: true })}>
              {t('products.resetFilters')}
            </Button>
          )}
        </Alert>
      )}
      {data && data.items.length > 0 && (
        <>
          <Card className="hidden md:block">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('products.columns.name')}</TableHead>
                  <TableHead>{t('products.columns.category')}</TableHead>
                  <TableHead className="text-right">{t('products.columns.price')}</TableHead>
                  <TableHead className="text-right">{t('products.columns.stock')}</TableHead>
                  {isOwner && <TableHead className="text-right">{t('products.columns.avgCost')}</TableHead>}
                  {isOwner && <TableHead className="text-right">{t('products.columns.markup')}</TableHead>}
                  <TableHead>{t('products.columns.trackExpiry')}</TableHead>
                  <TableHead>{t('products.columns.status')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((product) => (
                  <TableRow key={product.id}>
                    <TableCell>
                      <ProductLink product={product} />
                      <div className="font-mono text-xs text-muted-foreground">{t('products.code', { code: product.code })}</div>
                    </TableCell>
                    <TableCell>{product.category?.name ?? tc('dash')}</TableCell>
                    <TableCell className="text-right tabular-nums">{formatMoney(product.retailPrice)}</TableCell>
                    <TableCell className="text-right tabular-nums">
                      {formatQuantityNumber(product.qtyOnHand, product.unit)} {tc(`units.${product.unit}`)}
                    </TableCell>
                    {isOwnerProductView(product) && (
                      <TableCell className="text-right tabular-nums">
                        {product.avgCost ? formatMoney(product.avgCost) : tc('dash')}
                      </TableCell>
                    )}
                    {isOwnerProductView(product) && (
                      <TableCell className="text-right tabular-nums">{product.markupPct ? formatPercent(product.markupPct) : tc('dash')}</TableCell>
                    )}
                    <TableCell>{product.trackExpiry ? t('products.yes') : t('products.no')}</TableCell>
                    <TableCell>{!product.active && <Badge>{t('products.archivedBadge')}</Badge>}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          <ul className="flex flex-col gap-2 md:hidden">
            {data.items.map((product) => (
              <li key={product.id}>
                <Card>
                  <CardContent className="flex flex-col gap-1 pt-4">
                    <ProductLink product={product} />
                    <span className="text-sm tabular-nums">
                      {formatMoney(product.retailPrice)} ·{' '}
                      {t('products.stockShort', { qty: `${formatQuantityNumber(product.qtyOnHand, product.unit)} ${tc(`units.${product.unit}`)}` })}
                    </span>
                    {!product.active && <Badge className="self-start">{t('products.archivedBadge')}</Badge>}
                  </CardContent>
                </Card>
              </li>
            ))}
          </ul>
          {data.totalPages > 1 && (
            <nav className="flex items-center justify-between gap-2" aria-label={t('products.pageOf', { page: data.page + 1, pages: data.totalPages })}>
              <Button variant="outline" disabled={data.page === 0} onClick={() => update({ page: data.page - 1 })}>
                {t('products.prev')}
              </Button>
              <span className="text-sm text-muted-foreground">{t('products.pageOf', { page: data.page + 1, pages: data.totalPages })}</span>
              <Button variant="outline" disabled={data.page + 1 >= data.totalPages} onClick={() => update({ page: data.page + 1 })}>
                {t('products.next')}
              </Button>
            </nav>
          )}
        </>
      )}
    </div>
  )
}

function ProductLink({ product }: { product: ProductView }) {
  return (
    <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/catalog/products/${product.id}`}>
      {product.name}
    </Link>
  )
}
