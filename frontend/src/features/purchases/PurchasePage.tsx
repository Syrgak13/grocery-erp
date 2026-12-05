import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { ArrowLeft, Trash2 } from 'lucide-react'
import { useId, useRef, useState } from 'react'
import { useFieldArray, useForm, useWatch, type Path } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { api } from '@/shared/api/client'
import { ApiError, call, problemOf } from '@/shared/api/call'
import { productSearchQuery, queryRoots, suppliersQuery } from '@/shared/api/lookups'
import { problemText, type Problem } from '@/shared/api/problem'
import { isOwnerProductView, type PaymentStatus, type ProductView, type PurchaseView, type ReceiptTemplate } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { messageWithParams, translateMessage } from '@/shared/forms/messages'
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
import { Card, CardContent } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { PurchaseStatusBadge } from './PurchaseStatusBadge'

export const PAYMENT_BADGE_TEST_ID = 'purchase-payment'
import { purchaseKeys, purchaseQuery, receiptTemplateQuery } from './purchasesApi'
import { formPath, fromTemplate, lineAmount, purchaseSchema, toFormValues, toRequest, type PurchaseFormValues } from './purchaseSchema'

/** P07. Приёмка: новый документ, черновик или проведённый документ (только просмотр и отмена OWNER). */
export function PurchasePage() {
  const { t } = useTranslation('purchases')
  const { t: tOrders } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const param = useParams().id
  const isNew = param === undefined
  const id = Number(param)
  const valid = isNew || (Number.isSafeInteger(id) && id > 0)
  const query = useQuery({ ...purchaseQuery(id), enabled: !isNew && valid })
  // «Принять по заказу» (FR-058): /purchases/new?order=<id> — строки из открытого заказа
  const orderParam = Number(useSearchParams()[0].get('order'))
  const orderId = isNew && Number.isSafeInteger(orderParam) && orderParam > 0 ? orderParam : null
  const template = useQuery(receiptTemplateQuery(orderId ?? 0, orderId !== null))

  const back = (
    <Link to="/purchases" className="inline-flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline">
      <ArrowLeft className="size-4" aria-hidden="true" />
      {t('form.back')}
    </Link>
  )
  if (!valid || (query.isError && problemOf(query.error).status === 404)) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert variant="info">{t('form.notFound')}</Alert>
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
  if (!isNew && !query.data) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (orderId !== null && template.isError) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert variant="danger">
          {tOrders('receipt.loadFailed')} {problemText(problemOf(template.error))}
        </Alert>
      </div>
    )
  }
  if (orderId !== null && !template.data) return <p className="text-muted-foreground">{tc('loading')}</p>
  const purchase = query.data ?? null

  return (
    <div className="flex flex-col gap-4">
      {back}
      {purchase && purchase.status !== 'DRAFT' ? (
        <PostedPurchase purchase={purchase} />
      ) : (
        // Ключ постоянный: после первого сохранения адрес меняется на /purchases/:id, а редактор
        // остаётся тем же — так «Провести» в новом документе доводит сохранение и проведение до конца.
        <DraftEditor key="draft" purchase={purchase} template={orderId !== null ? (template.data ?? null) : null} />
      )}
    </div>
  )
}

type Warning = { line: number; code: 'EXPIRY_SUSPICIOUS' | 'ZERO_COST' }
type Flags = { confirmZeroCost: boolean; confirmSuspiciousExpiry: boolean }
const NO_FLAGS: Flags = { confirmZeroCost: false, confirmSuspiciousExpiry: false }

function warningsOf(problem: Problem): Warning[] {
  const raw = problem.params?.['warnings']
  return Array.isArray(raw) ? (raw as Warning[]) : []
}

function DraftEditor({ purchase, template }: { purchase: PurchaseView | null; template: ReceiptTemplate | null }) {
  const { t } = useTranslation('purchases')
  const { t: tOrders } = useTranslation('orders')
  const { t: tc } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const suppliers = useQuery(suppliersQuery())
  const form = useForm<PurchaseFormValues>({ resolver: zodResolver(purchaseSchema), defaultValues: !purchase && template ? fromTemplate(template) : toFormValues(purchase) })
  // Приёмка по заказу: поставщик — поставщик заказа, менять нельзя (сервер проверяет то же)
  const order = purchase?.purchaseOrder ?? (template ? { id: template.orderId, number: template.number } : null)
  const orderSupplier = purchase?.purchaseOrder ? purchase.supplier : template ? template.supplier : null
  const lines = useFieldArray({ control: form.control, name: 'lines' })
  const watched = useWatch({ control: form.control, name: 'lines' })
  const [warnings, setWarnings] = useState<Warning[]>([])
  const [flags, setFlags] = useState<Flags>(NO_FLAGS)
  // Ключ идемпотентности: один на версию документа и набор подтверждений — повтор после обрыва связи
  // уходит с тем же ключом, и сервер вернёт уже проведённый документ (ALGORITHMS §8).
  const keys = useRef(new Map<string, string>())
  const errors = form.formState.errors

  const showServerErrors = (problem: Problem): boolean => {
    let applied = false
    for (const error of problem.errors ?? []) {
      form.setError(formPath(error.field) as Path<PurchaseFormValues>, {
        type: 'server',
        message: messageWithParams(`errors:${error.code}`, error.params),
      })
      applied = true
    }
    return applied
  }

  const save = useMutation({
    mutationFn: (values: PurchaseFormValues) =>
      purchase
        ? call<PurchaseView>(
            api.PUT('/api/v1/purchases/{id}', {
              params: { path: { id: purchase.id } },
              body: { ...toRequest(values), version: purchase.version },
            }),
          )
        : call<PurchaseView>(
            api.POST('/api/v1/purchases', { body: { ...toRequest(values), ...(template ? { purchaseOrderId: template.orderId } : {}) } }),
          ),
    onSuccess: (saved) => {
      form.reset(toFormValues(saved))
      queryClient.setQueryData(purchaseKeys.one(saved.id), saved)
      void queryClient.invalidateQueries({ queryKey: purchaseKeys.all })
      if (!purchase) void navigate(`/purchases/${saved.id}`, { replace: true })
    },
    onError: (error) => showServerErrors(problemOf(error)),
  })

  const post = useMutation({
    mutationFn: ({ target, confirm }: { target: PurchaseView; confirm: Flags }) => {
      const slot = `${target.id}|${target.version}|${confirm.confirmZeroCost}|${confirm.confirmSuspiciousExpiry}`
      const key = keys.current.get(slot) ?? crypto.randomUUID()
      keys.current.set(slot, key)
      return call<PurchaseView>(
        api.POST('/api/v1/purchases/{id}/post', {
          params: { path: { id: target.id }, header: { 'Idempotency-Key': key } },
          body: confirm,
        }),
      )
    },
    onSuccess: (posted) => {
      setWarnings([])
      queryClient.setQueryData(purchaseKeys.one(posted.id), posted)
      void queryClient.invalidateQueries({ queryKey: purchaseKeys.all })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('form.posted'))
      if (!purchase) void navigate(`/purchases/${posted.id}`, { replace: true })
    },
    onError: (error) => {
      const problem = problemOf(error)
      if (problem.code === 'CONFIRMATION_REQUIRED') {
        setWarnings(warningsOf(problem))
        return
      }
      showServerErrors(problem)
    },
  })

  /** Несохранённые изменения сначала сохраняются, затем документ проводится. */
  const submitPost = (confirm: Flags) =>
    form.handleSubmit(async (values) => {
      let target = purchase
      if (!target || form.formState.isDirty) {
        try {
          target = await save.mutateAsync(values)
        } catch {
          return
        }
      }
      setFlags(confirm)
      post.mutate({ target, confirm })
    })()

  const remove = useMutation({
    mutationFn: (target: PurchaseView) => call<unknown>(api.DELETE('/api/v1/purchases/{id}', { params: { path: { id: target.id } } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: purchaseKeys.all })
      toast.success(t('form.deleted'))
      void navigate('/purchases', { replace: true })
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  const addProduct = (product: ProductView) => {
    lines.append({
      productId: product.id,
      productName: product.name,
      unit: product.unit,
      trackExpiry: product.trackExpiry,
      quantity: '',
      unitCost: isOwnerProductView(product) && product.lastPurchasePrice ? new Big(product.lastPurchasePrice).toString() : '',
      expiryDate: '',
      productionDate: '',
    })
  }

  const failed = save.error ?? post.error
  const problem = failed instanceof ApiError ? failed.problem : null
  const generalError = problem && problem.code !== 'CONFIRMATION_REQUIRED' && (problem.errors ?? []).length === 0 ? problem : null
  const total = (watched ?? []).reduce((sum, line) => sum.plus(lineAmount(line) ?? 0), new Big(0))
  const activeSuppliers = suppliers.data ?? []
  const keepArchived = purchase?.supplier && !activeSuppliers.some((s) => s.id === purchase.supplier?.id) ? [purchase.supplier] : []
  const busy = save.isPending || post.isPending

  return (
    <form
      className="flex flex-col gap-4"
      noValidate
      onSubmit={form.handleSubmit((values) =>
        save.mutate(values, {
          onSuccess: () => toast.success(t('form.saved')),
        }),
      )}
    >
      <header className="flex flex-wrap items-center gap-3">
        <h1 className="text-2xl font-semibold">{purchase ? t('form.draftTitle') : t('form.newTitle')}</h1>
        {purchase && <PurchaseStatusBadge status="DRAFT" />}
      </header>
      {generalError && <Alert variant="danger">{problemText(generalError)}</Alert>}
      {order && (
        <Alert variant="info">
          {tOrders('receipt.fromOrder', { number: order.number })}. {tOrders('receipt.hint')}
        </Alert>
      )}
      <Card>
        <CardContent className="grid gap-4 pt-4 md:grid-cols-3">
          <FormField label={t('form.supplier')} optional={t('form.optional')} error={errors.supplierId?.message}>
            <select
              className="h-10 rounded-md border border-input bg-card px-3 text-sm disabled:opacity-70"
              disabled={order !== null}
              {...form.register('supplierId')}
            >
              <option value="">{t('form.noSupplier')}</option>
              {[...keepArchived, ...activeSuppliers, ...(orderSupplier && ![...keepArchived, ...activeSuppliers].some((s) => s.id === orderSupplier.id) ? [orderSupplier] : [])].map((supplier) => (
                <option key={supplier.id} value={supplier.id}>
                  {supplier.name}
                </option>
              ))}
            </select>
          </FormField>
          <FormField label={t('form.invoiceNumber')} optional={t('form.optional')} error={errors.invoiceNumber?.message}>
            <Input autoComplete="off" maxLength={50} {...form.register('invoiceNumber')} />
          </FormField>
          <FormField label={t('form.invoiceDate')} optional={t('form.optional')} error={errors.invoiceDate?.message}>
            <Input type="date" {...form.register('invoiceDate')} />
          </FormField>
        </CardContent>
      </Card>

      <ProductPicker onPick={addProduct} />

      {lines.fields.length === 0 ? (
        <Alert variant="info">{t('form.noLines')}</Alert>
      ) : (
        <ul className="flex flex-col gap-3" aria-label={t('form.line.product')}>
          {lines.fields.map((field, index) => {
            const line = watched?.[index] ?? field
            const lineErrors = errors.lines?.[index]
            const amount = lineAmount(line)
            return (
              <li key={field.id}>
                <Card>
                  <CardContent className="flex flex-col gap-3 pt-4">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <span className="mr-2 text-sm text-muted-foreground">{index + 1}.</span>
                        <span className="font-medium">{field.productName}</span>
                        {lineErrors?.productId?.message && (
                          <p className="text-xs text-destructive">{translateMessage(lineErrors.productId.message)}</p>
                        )}
                      </div>
                      <Button
                        type="button"
                        variant="ghost"
                        size="icon"
                        aria-label={t('form.line.remove', { name: field.productName })}
                        onClick={() => lines.remove(index)}
                      >
                        <Trash2 aria-hidden="true" />
                      </Button>
                    </div>
                    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
                      <FormField label={`${t('form.line.quantity')}, ${tc(`units.${field.unit}`)}`} error={lineErrors?.quantity?.message}>
                        <Input inputMode="decimal" autoComplete="off" {...form.register(`lines.${index}.quantity`)} />
                      </FormField>
                      <FormField label={t('form.line.unitCost')} error={lineErrors?.unitCost?.message}>
                        <Input inputMode="decimal" autoComplete="off" {...form.register(`lines.${index}.unitCost`)} />
                      </FormField>
                      {field.trackExpiry && (
                        <>
                          <FormField label={t('form.line.expiryDate')} error={lineErrors?.expiryDate?.message}>
                            <Input type="date" {...form.register(`lines.${index}.expiryDate`)} />
                          </FormField>
                          <FormField label={t('form.line.productionDate')} optional={t('form.optional')} error={lineErrors?.productionDate?.message}>
                            <Input type="date" {...form.register(`lines.${index}.productionDate`)} />
                          </FormField>
                        </>
                      )}
                      <div className="flex flex-col gap-1.5">
                        <span className="text-sm font-medium">{t('form.line.amount')}</span>
                        <span className="flex h-10 items-center tabular-nums">{amount ? formatMoney(amount) : tc('dash')}</span>
                      </div>
                    </div>
                  </CardContent>
                </Card>
              </li>
            )
          })}
        </ul>
      )}

      <div className="flex flex-wrap items-center justify-between gap-3 border-t pt-4">
        <p className="text-lg">
          {t('form.total')}: <span className="font-semibold tabular-nums">{formatMoney(total)}</span>
        </p>
        <div className="flex flex-wrap gap-2">
          {purchase && (
            <AlertDialog>
              <AlertDialogTrigger asChild>
                <Button type="button" variant="ghost" disabled={busy}>
                  {t('form.delete')}
                </Button>
              </AlertDialogTrigger>
              <AlertDialogContent>
                <AlertDialogTitle>{t('form.deleteTitle')}</AlertDialogTitle>
                <AlertDialogDescription>{t('form.deleteDescription')}</AlertDialogDescription>
                <AlertDialogFooter>
                  <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
                  <AlertDialogAction onClick={() => remove.mutate(purchase)}>{t('form.delete')}</AlertDialogAction>
                </AlertDialogFooter>
              </AlertDialogContent>
            </AlertDialog>
          )}
          <Button type="submit" variant="outline" disabled={busy}>
            {save.isPending ? t('form.saving') : t('form.save')}
          </Button>
          <Button type="button" disabled={busy || lines.fields.length === 0} onClick={() => void submitPost(NO_FLAGS)}>
            {post.isPending ? t('form.posting') : t('form.post')}
          </Button>
        </div>
      </div>

      <AlertDialog open={warnings.length > 0} onOpenChange={(open) => !open && setWarnings([])}>
        <AlertDialogContent>
          <AlertDialogTitle>{t('form.confirmTitle')}</AlertDialogTitle>
          <AlertDialogDescription>{t('form.confirmDescription')}</AlertDialogDescription>
          <ul className="flex list-disc flex-col gap-1 pl-5 text-sm">
            {warnings.map((warning) => (
              <li key={`${warning.line}-${warning.code}`}>{t(`form.warning.${warning.code}`, { line: warning.line + 1 })}</li>
            ))}
          </ul>
          <AlertDialogFooter>
            <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
            <AlertDialogAction
              onClick={() =>
                void submitPost({
                  confirmZeroCost: flags.confirmZeroCost || warnings.some((w) => w.code === 'ZERO_COST'),
                  confirmSuspiciousExpiry: flags.confirmSuspiciousExpiry || warnings.some((w) => w.code === 'EXPIRY_SUSPICIOUS'),
                })
              }
            >
              {t('form.confirmPost')}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </form>
  )
}

/** Поиск товара для новой строки: название, код или штрихкод (сканер вводит штрихкод как текст). */
function ProductPicker({ onPick }: { onPick: (product: ProductView) => void }) {
  const { t } = useTranslation('purchases')
  const inputId = useId()
  const [q, setQ] = useState('')
  const term = q.trim()
  const results = useQuery(productSearchQuery(term))
  const items = term ? (results.data?.items ?? []) : []

  return (
    <Card>
      <CardContent className="flex flex-col gap-2 pt-4">
        <Label htmlFor={inputId}>{t('form.addProduct')}</Label>
        <Input
          id={inputId}
          type="search"
          autoComplete="off"
          placeholder={t('form.searchPlaceholder')}
          value={q}
          onChange={(event) => setQ(event.target.value)}
          onKeyDown={(event) => {
            // Enter после сканирования штрихкода добавляет единственный найденный товар
            if (event.key === 'Enter') {
              event.preventDefault()
              if (items.length === 1 && items[0]) {
                onPick(items[0])
                setQ('')
              }
            }
          }}
        />
        {term && results.data && items.length === 0 && <p className="text-sm text-muted-foreground">{t('form.noResults')}</p>}
        {items.length > 0 && (
          <ul className="flex flex-col divide-y rounded-md border">
            {items.map((product) => (
              <li key={product.id}>
                <button
                  type="button"
                  className="flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-sm hover:bg-muted"
                  onClick={() => {
                    onPick(product)
                    setQ('')
                  }}
                >
                  <span>{product.name}</span>
                  <span className="font-mono text-xs text-muted-foreground">{product.code}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  )
}

/** Проведённая или отменённая приёмка: только просмотр; OWNER может отменить проведённую (FR-054). */
function PostedPurchase({ purchase }: { purchase: PurchaseView }) {
  const { t } = useTranslation('purchases')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const queryClient = useQueryClient()
  const cancelKey = useRef(crypto.randomUUID())
  const cancel = useMutation({
    mutationFn: () =>
      call<PurchaseView>(
        api.POST('/api/v1/purchases/{id}/cancel', {
          params: { path: { id: purchase.id }, header: { 'Idempotency-Key': cancelKey.current } },
        }),
      ),
    onSuccess: (cancelled) => {
      queryClient.setQueryData(purchaseKeys.one(cancelled.id), cancelled)
      void queryClient.invalidateQueries({ queryKey: purchaseKeys.all })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('form.cancelled'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  const payment = useMutation({
    mutationFn: (status: PaymentStatus) =>
      call<PurchaseView>(
        api.PATCH('/api/v1/purchases/{id}/payment-status', { params: { path: { id: purchase.id } }, body: { status } }),
      ),
    onSuccess: (updated) => {
      queryClient.setQueryData(purchaseKeys.one(updated.id), updated)
      void queryClient.invalidateQueries({ queryKey: purchaseKeys.all })
      void queryClient.invalidateQueries({ queryKey: queryRoots.suppliers })
      toast.success(updated.paymentStatus === 'PAID' ? t('payment.markedPaid') : t('payment.markedUnpaid'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  const paid = purchase.paymentStatus === 'PAID'

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex flex-col gap-1">
          <div className="flex flex-wrap items-center gap-3">
            <h1 className="text-2xl font-semibold">{t('form.postedTitle', { number: purchase.number ?? '' })}</h1>
            <PurchaseStatusBadge status={purchase.status} />
            {purchase.paymentStatus && (
              <Badge variant={paid ? 'success' : 'warning'} data-testid={PAYMENT_BADGE_TEST_ID}>
                {t(`payment.${purchase.paymentStatus}`)}
              </Badge>
            )}
          </div>
          <p className="text-sm text-muted-foreground">
            {[
              purchase.supplier?.name,
              purchase.invoiceNumber && `${t('form.invoiceNumber')}: ${purchase.invoiceNumber}`,
              purchase.invoiceDate && formatBusinessDate(purchase.invoiceDate),
            ]
              .filter(Boolean)
              .join(' · ')}
          </p>
        </div>
        {isOwner && purchase.status === 'POSTED' && (
          <div className="flex flex-wrap gap-2">
          {purchase.paymentStatus && (
            <Button variant="outline" disabled={payment.isPending} onClick={() => payment.mutate(paid ? 'UNPAID' : 'PAID')}>
              {paid ? t('payment.markUnpaid') : t('payment.markPaid')}
            </Button>
          )}
          <AlertDialog>
            <AlertDialogTrigger asChild>
              <Button variant="outline" disabled={cancel.isPending}>
                {t('form.cancel')}
              </Button>
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogTitle>{t('form.cancelTitle')}</AlertDialogTitle>
              <AlertDialogDescription>{t('form.cancelDescription')}</AlertDialogDescription>
              <AlertDialogFooter>
                <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
                <AlertDialogAction onClick={() => cancel.mutate()}>{t('form.cancel')}</AlertDialogAction>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
          </div>
        )}
      </header>
      {purchase.postedAt && purchase.status === 'POSTED' && (
        <Alert variant="info">{t('form.postedInfo', { date: formatInstant(purchase.postedAt) })}</Alert>
      )}
      {purchase.cancelledAt && <Alert variant="info">{t('form.cancelledInfo', { date: formatInstant(purchase.cancelledAt) })}</Alert>}
      <Card className="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('form.line.product')}</TableHead>
              <TableHead className="text-right">{t('form.line.quantity')}</TableHead>
              <TableHead className="text-right">{t('form.line.unitCost')}</TableHead>
              <TableHead>{t('form.line.expiryDate')}</TableHead>
              <TableHead className="text-right">{t('form.line.amount')}</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {purchase.lines.map((line) => (
              <TableRow key={line.id}>
                <TableCell>
                  <Link className="text-primary underline-offset-4 hover:underline" to={`/catalog/products/${line.productId}?tab=batches`}>
                    {line.productName}
                  </Link>
                  {line.batchNumber !== null && (
                    <div className="font-mono text-xs text-muted-foreground">{t('form.line.batch', { number: line.batchNumber })}</div>
                  )}
                </TableCell>
                <TableCell className="text-right tabular-nums">
                  {formatQuantityNumber(line.quantity, line.unit)} {tc(`units.${line.unit}`)}
                </TableCell>
                <TableCell className="text-right tabular-nums">{formatMoney(line.unitCost)}</TableCell>
                <TableCell className="tabular-nums">{line.expiryDate ? formatBusinessDate(line.expiryDate) : tc('dash')}</TableCell>
                <TableCell className="text-right tabular-nums">{formatMoney(line.lineAmount)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      <p className="self-end text-lg">
        {t('form.total')}: <span className="font-semibold tabular-nums">{formatMoney(purchase.totalAmount)}</span>
      </p>
    </div>
  )
}
