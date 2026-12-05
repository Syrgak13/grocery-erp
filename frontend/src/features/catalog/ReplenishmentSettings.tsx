import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots, suppliersQuery } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { ProductReplenishmentRequest, ProductReplenishmentView } from '@/shared/api/types'
import { formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'

export const REPL_SETTINGS_TEST_ID = 'product-replenishment'

function settingsKey(productId: number) {
  return [...queryRoots.replenishment, 'product', productId] as const
}

/**
 * Параметры пополнения товара (FR-028, AC-CAT-10) и сроки поставки по поставщикам (FR-044, AC-SUP-03).
 * Только OWNER: маршрут /products/{id}/replenishment закрыт для STAFF на сервере.
 */
export function ReplenishmentSettings({ productId, canEdit }: { productId: number; canEdit: boolean }) {
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: settingsKey(productId),
    queryFn: () =>
      call<ProductReplenishmentView>(api.GET('/api/v1/products/{id}/replenishment', { params: { path: { id: productId } } })),
    staleTime: 0,
  })
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  return <SettingsForm key={JSON.stringify(query.data)} settings={query.data} canEdit={canEdit} />
}

const plain = (value: string | null) => (value === null ? '' : new Big(value).toString())

function SettingsForm({ settings, canEdit }: { settings: ProductReplenishmentView; canEdit: boolean }) {
  const { t } = useTranslation('replenishment')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const ids = { supplier: useId(), safety: useId(), multiple: useId(), min: useId() }
  const [preferred, setPreferred] = useState(settings.preferredSupplierId ? String(settings.preferredSupplierId) : '')
  const [safety, setSafety] = useState(settings.safetyDays === null ? '' : String(settings.safetyDays))
  const [multiple, setMultiple] = useState(plain(settings.orderMultiple))
  const [minOrder, setMinOrder] = useState(plain(settings.minOrderQty))
  const [leads, setLeads] = useState<Record<number, string>>(() =>
    Object.fromEntries(settings.suppliers.map((link) => [link.supplierId, link.leadTimeDays === null ? '' : String(link.leadTimeDays)])),
  )
  const [error, setError] = useState<string | null>(null)
  const unit = tc(`units.${settings.unit}`)

  const save = useMutation({
    mutationFn: () => {
      const body: ProductReplenishmentRequest = {
        ...(preferred ? { preferredSupplierId: Number(preferred) } : {}),
        ...(safety.trim() ? { safetyDays: Number(safety.trim()) } : {}),
        ...(multiple.trim() ? { orderMultiple: multiple.trim().replace(',', '.') } : {}),
        ...(minOrder.trim() ? { minOrderQty: minOrder.trim().replace(',', '.') } : {}),
        suppliers: settings.suppliers.map((link) => ({
          supplierId: link.supplierId,
          ...((leads[link.supplierId] ?? '').trim() ? { leadTimeDays: Number((leads[link.supplierId] ?? '').trim()) } : {}),
        })),
      }
      return call<ProductReplenishmentView>(
        api.PUT('/api/v1/products/{id}/replenishment', { params: { path: { id: settings.productId } }, body }),
      )
    },
    onSuccess: (saved) => {
      setError(null)
      toast.success(t('settings.saved'))
      queryClient.setQueryData(settingsKey(saved.productId), saved)
      void queryClient.invalidateQueries({ queryKey: queryRoots.replenishment })
    },
    onError: (failure) => setError(problemText(problemOf(failure))),
  })

  const field = 'h-10 rounded-md border border-input bg-card px-3 text-sm'
  return (
    <Card data-testid={REPL_SETTINGS_TEST_ID}>
      <CardHeader>
        <h2 className="text-lg font-semibold">{t('settings.title')}</h2>
      </CardHeader>
      <CardContent className="flex flex-col gap-4">
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={ids.supplier}>{t('settings.preferredSupplier')}</Label>
            <select id={ids.supplier} className={field} disabled={!canEdit} value={preferred} onChange={(event) => setPreferred(event.target.value)}>
              <option value="">{t('settings.noPreferred')}</option>
              <PreferredOptions settings={settings} />
            </select>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={ids.safety}>{t('settings.safetyDays')}</Label>
            <Input id={ids.safety} inputMode="numeric" disabled={!canEdit} value={safety} onChange={(event) => setSafety(event.target.value)} />
            <span className="text-xs text-muted-foreground">{t('settings.storeDefault', { value: settings.defaults.safetyDays })}</span>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={ids.multiple}>
              {t('settings.orderMultiple')}, {unit}
            </Label>
            <Input id={ids.multiple} inputMode="decimal" disabled={!canEdit} value={multiple} onChange={(event) => setMultiple(event.target.value)} />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor={ids.min}>
              {t('settings.minOrderQty')}, {unit}
            </Label>
            <Input id={ids.min} inputMode="decimal" disabled={!canEdit} value={minOrder} onChange={(event) => setMinOrder(event.target.value)} />
          </div>
        </div>
        <h3 className="font-medium">{t('settings.suppliersTitle')}</h3>
        {settings.suppliers.length === 0 ? (
          <p className="text-sm text-muted-foreground">{t('settings.noSuppliers')}</p>
        ) : (
          <div className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('order.supplier')}</TableHead>
                  <TableHead>{t('settings.leadTime')}</TableHead>
                  <TableHead className="text-right">{t('settings.lastPrice')}</TableHead>
                  <TableHead>{t('settings.lastAt')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {settings.suppliers.map((link) => (
                  <TableRow key={link.supplierId}>
                    <TableCell>
                      {link.name}
                      {!link.active && <span className="text-muted-foreground"> ({t('settings.archived')})</span>}
                    </TableCell>
                    <TableCell>
                      <Input
                        className="w-24"
                        inputMode="numeric"
                        aria-label={`${t('settings.leadTime')}: ${link.name}`}
                        disabled={!canEdit}
                        value={leads[link.supplierId] ?? ''}
                        onChange={(event) => setLeads((current) => ({ ...current, [link.supplierId]: event.target.value }))}
                      />
                      <span className="text-xs text-muted-foreground">
                        {t('settings.supplierLead', { value: link.supplierLeadTimeDays ?? settings.defaults.leadTimeDays })}
                      </span>
                    </TableCell>
                    <TableCell className="text-right tabular-nums">{link.lastPurchasePrice ? formatMoney(link.lastPurchasePrice) : tc('dash')}</TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{link.lastPurchaseAt ? formatInstant(link.lastPurchaseAt) : tc('dash')}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        )}
        {error && <Alert variant="danger">{error}</Alert>}
        {canEdit && (
          <div>
            <Button disabled={save.isPending} onClick={() => save.mutate()}>
              {t('settings.save')}
            </Button>
          </div>
        )}
      </CardContent>
    </Card>
  )
}

/** Предпочтительный — любой действующий поставщик магазина; уже выбранный архивный остаётся в списке. */
function PreferredOptions({ settings }: { settings: ProductReplenishmentView }) {
  const suppliers = useQuery(suppliersQuery())
  const list = suppliers.data ?? []
  const current = settings.suppliers.find((link) => link.supplierId === settings.preferredSupplierId)
  const extra = settings.preferredSupplierId !== null && !list.some((s) => s.id === settings.preferredSupplierId) && current ? [{ id: current.supplierId, name: current.name }] : []
  return (
    <>
      {[...extra, ...list].map((supplier) => (
        <option key={supplier.id} value={supplier.id}>
          {supplier.name}
        </option>
      ))}
    </>
  )
}
