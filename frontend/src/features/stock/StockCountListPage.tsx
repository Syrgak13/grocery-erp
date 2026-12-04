import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { categoriesLookupQuery } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { ProductView, StockCountScope, StockCountView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle, DialogTrigger } from '@/shared/ui/dialog'
import { FormField } from '@/shared/ui/form-field'
import { PageHeader } from '@/shared/ui/page-header'
import { RadioGroup, RadioGroupItem } from '@/shared/ui/radio-group'
import { Label } from '@/shared/ui/label'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { Pager } from './Pager'
import { readPage } from './readPage'
import { ProductSearch } from './ProductSearch'
import { stockCountsQuery, stockKeys } from './stockApi'

/** Инвентаризации (FR-081–FR-087): список и создание; суммы видит только OWNER. */
export function StockCountListPage() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const [params, setParams] = useSearchParams()
  const page = readPage(params.get('page'))
  const list = useQuery(stockCountsQuery(page))
  const data = list.data

  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('counts.title')} description={t('counts.description')} actions={<CreateCountDialog />} />
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('counts.loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {data && data.items.length === 0 && <Alert variant="info">{t('counts.empty')}</Alert>}
      {data && data.items.length > 0 && (
        <>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('counts.columns.number')}</TableHead>
                  <TableHead>{t('counts.columns.created')}</TableHead>
                  <TableHead>{t('counts.columns.scope')}</TableHead>
                  <TableHead className="text-right">{t('counts.columns.progress')}</TableHead>
                  {isOwner && <TableHead className="text-right">{t('counts.columns.shortage')}</TableHead>}
                  {isOwner && <TableHead className="text-right">{t('counts.columns.surplus')}</TableHead>}
                  <TableHead>{t('counts.columns.status')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((item) => (
                  <TableRow key={item.id}>
                    <TableCell>
                      <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/stock-counts/${item.id}`}>
                        {item.number !== null ? t('counts.number', { number: item.number }) : t('counts.draftNumber')}
                      </Link>
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(item.postedAt ?? item.createdAt)}</TableCell>
                    <TableCell>{t(`counts.scope.${item.scopeType}`)}</TableCell>
                    <TableCell className="text-right tabular-nums">
                      {t('counts.progress', { counted: item.countedCount, total: item.lineCount })}
                    </TableCell>
                    {isOwner && <TableCell className="text-right tabular-nums">{item.shortageCost ? formatMoney(item.shortageCost) : tc('dash')}</TableCell>}
                    {isOwner && <TableCell className="text-right tabular-nums">{item.surplusCost ? formatMoney(item.surplusCost) : tc('dash')}</TableCell>}
                    <TableCell>
                      <Badge variant={item.status === 'POSTED' ? 'success' : 'neutral'}>{t(`counts.status.${item.status}`)}</Badge>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          <Pager page={data.page} pages={data.totalPages} onPage={(next) => setParams(next ? { page: String(next) } : {}, { replace: true })} />
        </>
      )}
    </div>
  )
}

const SCOPES: readonly Exclude<StockCountScope, 'QUICK'>[] = ['ALL', 'CATEGORY', 'LIST']

function CreateCountDialog() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [scope, setScope] = useState<Exclude<StockCountScope, 'QUICK'>>('ALL')
  const [categoryId, setCategoryId] = useState<number | null>(null)
  const [products, setProducts] = useState<ProductView[]>([])
  const categories = useQuery({ ...categoriesLookupQuery(), enabled: open && scope === 'CATEGORY' })

  const create = useMutation({
    mutationFn: () =>
      call<StockCountView>(
        api.POST('/api/v1/stock-counts', {
          body: {
            scopeType: scope,
            ...(scope === 'CATEGORY' && categoryId !== null ? { categoryId } : {}),
            ...(scope === 'LIST' ? { productIds: products.map((p) => p.id) } : {}),
          },
        }),
      ),
    onSuccess: (count) => {
      void queryClient.invalidateQueries({ queryKey: stockKeys.counts })
      toast.success(t('counts.created'))
      setOpen(false)
      void navigate(`/stock-counts/${count.id}`)
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  const ready = scope === 'ALL' || (scope === 'CATEGORY' && categoryId !== null) || (scope === 'LIST' && products.length > 0)

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button>
          <Plus aria-hidden="true" />
          {t('counts.add')}
        </Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('counts.createTitle')}</DialogTitle>
          <DialogDescription>{t('counts.description')}</DialogDescription>
        </DialogHeader>
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-1 text-sm font-medium">{t('counts.scopeLabel')}</legend>
          <RadioGroup value={scope} onValueChange={(value) => setScope(value as Exclude<StockCountScope, 'QUICK'>)}>
            {SCOPES.map((item) => (
              <div key={item} className="flex items-center gap-2">
                <RadioGroupItem id={`scope-${item}`} value={item} />
                <Label htmlFor={`scope-${item}`}>{t(`counts.scope.${item}`)}</Label>
              </div>
            ))}
          </RadioGroup>
        </fieldset>
        {scope === 'CATEGORY' && (
          <FormField label={t('counts.category')}>
            <select
              className="h-10 rounded-md border border-input bg-card px-3 text-sm"
              value={categoryId ?? ''}
              onChange={(event) => setCategoryId(Number(event.target.value) || null)}
            >
              <option value="">{tc('dash')}</option>
              {(categories.data ?? []).map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
          </FormField>
        )}
        {scope === 'LIST' && (
          <div className="flex flex-col gap-2">
            <ProductSearch
              label={t('counts.products')}
              onPick={(product) => setProducts(products.some((p) => p.id === product.id) ? products : [...products, product])}
            />
            <ul className="flex flex-wrap gap-2">
              {products.map((product) => (
                <li key={product.id}>
                  <Button variant="outline" size="sm" onClick={() => setProducts(products.filter((p) => p.id !== product.id))}>
                    {product.name} ×
                  </Button>
                </li>
              ))}
            </ul>
          </div>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => setOpen(false)}>
            {tc('actions.cancel')}
          </Button>
          <Button disabled={!ready || create.isPending} onClick={() => create.mutate()}>
            {t('counts.create')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
