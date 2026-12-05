import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { ChevronDown, ChevronUp } from 'lucide-react'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { queryRoots, suppliersQuery } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import { isOwnerSupplierView, type ReplenishmentGroup, type ReplenishmentItem } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { explanationNumber } from '@/shared/replenishment/explanationNumber'
import { ReplenishmentExplanationText } from '@/shared/replenishment/ReplenishmentExplanation'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { createOrder, recommendationsQuery, type SupplierFilter } from './replenishmentApi'

export const REPL_GROUP_TEST_ID = 'replenishment-group'
export const REPL_ROW_TEST_ID = 'replenishment-row'

const QTY = /^\d{1,9}([.,]\d{1,3})?$/

function readFilter(value: string): SupplierFilter {
  if (value === '') return null
  const id = Number(value)
  return Number.isSafeInteger(id) && id >= 0 ? id : null
}

/**
 * «Пополнение» (FR-191–FR-198): рекомендации по поставщикам с объяснением. Только совет — заказ
 * создаёт OWNER, количество можно изменить, рекомендация и объяснение сохраняются в строке (FR-194).
 */
export function ReplenishmentPage() {
  const { t } = useTranslation('replenishment')
  const { t: tc } = useTranslation()
  const supplierId = useId()
  const [supplier, setSupplier] = useState<SupplierFilter>(null)
  const [params] = useSearchParams()
  // `?urgent=1` — переход с виджета панели «Срочно» (AC-DASH-04)
  const [urgentOnly, setUrgentOnly] = useState(() => params.get('urgent') === '1')
  const query = useQuery(recommendationsQuery(supplier, urgentOnly))
  const suppliers = useQuery(suppliersQuery())
  const data = query.data

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('title')}
        description={data ? t('description', { date: formatBusinessDate(data.today) }) : undefined}
        actions={
          <Button asChild variant="outline">
            <Link to="/purchase-orders">{tc('nav.orders')}</Link>
          </Button>
        }
      />
      <div className="flex flex-wrap items-end gap-4">
        <div className="flex min-w-56 flex-col gap-1.5">
          <Label htmlFor={supplierId}>{t('filters.supplier')}</Label>
          <select
            id={supplierId}
            className="h-10 rounded-md border border-input bg-card px-3 text-sm"
            value={supplier ?? ''}
            onChange={(event) => setSupplier(readFilter(event.target.value))}
          >
            <option value="">{t('filters.allSuppliers')}</option>
            {(suppliers.data ?? []).map((item) => (
              <option key={item.id} value={item.id}>
                {item.name}
              </option>
            ))}
            <option value="0">{t('filters.noSupplier')}</option>
          </select>
        </div>
        <label className="flex h-10 items-center gap-2 text-sm">
          <input type="checkbox" className="size-4" checked={urgentOnly} onChange={(event) => setUrgentOnly(event.target.checked)} />
          {t('filters.urgentOnly')}
        </label>
        {data && <p className="flex h-10 items-center text-sm text-muted-foreground">{t('summary', { total: data.total, urgent: data.urgent })}</p>}
      </div>
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {data && data.groups.length === 0 && <Alert variant="info">{t('empty')}</Alert>}
      {data?.groups.map((group) => (
        <GroupCard
          key={`${group.supplier?.id ?? 0}|${supplier}|${urgentOnly}`}
          group={group}
          suppliers={(suppliers.data ?? []).filter((item) => !isOwnerSupplierView(item) || item.active)}
        />
      ))}
    </div>
  )
}

type Row = { include: boolean; qty: string }

function GroupCard({ group, suppliers }: { group: ReplenishmentGroup; suppliers: { id: number; name: string }[] }) {
  const { t } = useTranslation('replenishment')
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const supplierFieldId = useId()
  const dateId = useId()
  const [rows, setRows] = useState<Record<number, Row>>(() =>
    Object.fromEntries(
      group.items.map((item) => [item.product.id, { include: item.recommended, qty: item.recommended ? new Big(item.quantity).toString() : '' }]),
    ),
  )
  const [pickedSupplier, setPickedSupplier] = useState('')
  const [expectedDate, setExpectedDate] = useState('')
  const [error, setError] = useState<string | null>(null)

  const chosen = group.items.filter((item) => {
    const row = rows[item.product.id]
    return row?.include && QTY.test(row.qty.trim()) && new Big(row.qty.trim().replace(',', '.')).gt(0)
  })
  const targetSupplier = group.supplier?.id ?? (pickedSupplier ? Number(pickedSupplier) : null)

  const create = useMutation({
    mutationFn: () =>
      createOrder({
        supplierId: targetSupplier ?? 0,
        ...(expectedDate ? { expectedDate } : {}),
        lines: chosen.map((item) => ({ productId: item.product.id, quantity: (rows[item.product.id]?.qty ?? '').trim().replace(',', '.') })),
      }),
    onSuccess: (created) => {
      toast.success(t('order.created'))
      void queryClient.invalidateQueries({ queryKey: queryRoots.replenishment })
      void queryClient.invalidateQueries({ queryKey: queryRoots.purchaseOrders })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void navigate(`/purchase-orders/${created.orderId}`)
    },
    onError: (failure) => setError(problemText(problemOf(failure))),
  })

  const update = (productId: number, patch: Partial<Row>) =>
    setRows((current) => ({ ...current, [productId]: { include: false, qty: '', ...current[productId], ...patch } }))

  const submit = () => {
    setError(null)
    if (chosen.length === 0) {
      setError(t('order.nothingSelected'))
      return
    }
    create.mutate()
  }

  return (
    <Card data-testid={REPL_GROUP_TEST_ID} data-supplier={group.supplier?.id ?? 0}>
      <CardHeader className="flex flex-col gap-1">
        <h2 className="text-lg font-semibold">{group.supplier?.name ?? t('group.noSupplier')}</h2>
        {!group.supplier && <p className="text-sm text-muted-foreground">{t('group.noSupplierHint')}</p>}
      </CardHeader>
      <CardContent className="flex flex-col gap-4">
        <div className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead className="w-8" />
                <TableHead>{t('columns.product')}</TableHead>
                <TableHead className="text-right">{t('columns.available')}</TableHead>
                <TableHead className="text-right">{t('columns.expected')}</TableHead>
                <TableHead className="text-right">{t('columns.recommended')}</TableHead>
                <TableHead>{t('columns.quantity')}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {group.items.map((item) => (
                <ItemRow
                  key={item.product.id}
                  item={item}
                  row={rows[item.product.id] ?? { include: false, qty: '' }}
                  onChange={(patch) => update(item.product.id, patch)}
                />
              ))}
            </TableBody>
          </Table>
        </div>
        <div className="flex flex-wrap items-end gap-3 border-t pt-4">
          {!group.supplier && (
            <div className="flex min-w-56 flex-col gap-1.5">
              <Label htmlFor={supplierFieldId}>{t('order.supplier')}</Label>
              <select
                id={supplierFieldId}
                className="h-10 rounded-md border border-input bg-card px-3 text-sm"
                value={pickedSupplier}
                onChange={(event) => setPickedSupplier(event.target.value)}
              >
                <option value="">{t('order.pickSupplier')}</option>
                {suppliers.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.name}
                  </option>
                ))}
              </select>
            </div>
          )}
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={dateId}>{t('order.expectedDate')}</Label>
            <Input id={dateId} type="date" value={expectedDate} onChange={(event) => setExpectedDate(event.target.value)} />
          </div>
          <span className="flex h-10 items-center text-sm text-muted-foreground">{t('group.selected', { count: chosen.length })}</span>
          <Button disabled={create.isPending || targetSupplier === null} onClick={submit}>
            {t('group.createOrder')}
          </Button>
        </div>
        {error && <Alert variant="danger">{error}</Alert>}
      </CardContent>
    </Card>
  )
}

function ItemRow({ item, row, onChange }: { item: ReplenishmentItem; row: Row; onChange: (patch: Partial<Row>) => void }) {
  const { t } = useTranslation('replenishment')
  const { t: tc } = useTranslation()
  const [open, setOpen] = useState(false)
  const p = item.explanation.params
  const unit = tc(`units.${item.product.unit}`)
  const invalid = row.include && row.qty.trim() !== '' && !QTY.test(row.qty.trim())
  return (
    <>
      <TableRow data-testid={REPL_ROW_TEST_ID} data-product={item.product.id}>
        <TableCell>
          <input
            type="checkbox"
            className="size-4"
            aria-label={t('include', { name: item.product.name })}
            checked={row.include}
            onChange={(event) => onChange({ include: event.target.checked })}
          />
        </TableCell>
        <TableCell>
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-medium">{item.product.name}</span>
            {item.urgent && <Badge variant="danger">{t('badge.urgent')}</Badge>}
            {item.lowData && <Badge variant="warning">{t('badge.lowData')}</Badge>}
            {item.flags.includes('CAPPED_BY_SHELF_LIFE') && <Badge variant="info">{t('badge.capped')}</Badge>}
            {item.flags.includes('MIN_ORDER_EXCEEDS_SHELF_LIFE') && <Badge variant="warning">{t('badge.minOrderExceeds')}</Badge>}
          </div>
          <p className="text-xs text-muted-foreground">{t(`source.${item.supplierSource}`)}</p>
          <Button variant="link" size="sm" className="h-auto px-0" aria-expanded={open} onClick={() => setOpen(!open)}>
            {open ? <ChevronUp aria-hidden="true" /> : <ChevronDown aria-hidden="true" />}
            {open ? t('hideExplanation') : t('showExplanation')}
          </Button>
        </TableCell>
        <TableCell className="text-right tabular-nums">
          {explanationNumber(p.A)} {unit}
        </TableCell>
        <TableCell className="text-right tabular-nums">
          {explanationNumber(p.E)} {unit}
        </TableCell>
        <TableCell className="text-right font-medium tabular-nums">
          {item.recommended ? `${explanationNumber(item.quantity)} ${unit}` : t('notRecommended')}
        </TableCell>
        <TableCell>
          <Input
            className="w-28"
            inputMode="decimal"
            autoComplete="off"
            aria-label={t('quantityLabel', { name: item.product.name })}
            aria-invalid={invalid}
            value={row.qty}
            onChange={(event) => onChange({ qty: event.target.value, include: event.target.value.trim() !== '' })}
          />
        </TableCell>
      </TableRow>
      {open && (
        <TableRow>
          <TableCell />
          <TableCell colSpan={5}>
            <ReplenishmentExplanationText explanation={item.explanation} />
          </TableCell>
        </TableRow>
      )}
    </>
  )
}
