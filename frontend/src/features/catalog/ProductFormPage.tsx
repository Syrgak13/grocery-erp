import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Plus, X } from 'lucide-react'
import { useId, type ComponentProps, type ReactNode } from 'react'
import { Controller, useFieldArray, useForm, useWatch, type Control } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText, type Problem } from '@/shared/api/problem'
import { isOwnerProductView, UNITS, type ProductView } from '@/shared/api/types'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Switch } from '@/shared/ui/switch'
import { toast } from '@/shared/ui/toast'
import { catalogKeys, categoriesQuery, productQuery } from './catalogApi'
import { categoryOptions } from './categoryTree'
import { normalizePrice, productSchema, type ProductFormValues } from './productSchema'

const SELECT_CLASS = 'h-10 rounded-md border border-input bg-card px-3 text-sm disabled:opacity-50'

/** P03b. Форма товара: создание (`/catalog/products/new`) и изменение (`/:id/edit`), только OWNER (FR-021, FR-022). */
export function ProductFormPage() {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  const params = useParams()
  const id = params.id === undefined ? null : Number(params.id)
  const product = useQuery({ ...productQuery(id ?? 0), enabled: id !== null && Number.isSafeInteger(id) && id > 0 })

  if (id !== null) {
    if (product.isError) {
      const problem = problemOf(product.error)
      return <Alert variant={problem.status === 404 ? 'info' : 'danger'}>{problem.status === 404 ? t('detail.notFound') : problemText(problem)}</Alert>
    }
    if (!product.data) return <p className="text-muted-foreground">{tc('loading')}</p>
    if (!isOwnerProductView(product.data)) return null
  }
  return <ProductForm key={product.data?.version ?? 'new'} product={product.data ?? null} />
}

function toValues(product: ProductView | null): ProductFormValues {
  return {
    name: product?.name ?? '',
    categoryId: product?.category ? String(product.category.id) : '',
    unit: product?.unit ?? 'PCS',
    retailPrice: product?.retailPrice ?? '',
    trackExpiry: product?.trackExpiry ?? true,
    shelfLifeDays: product?.shelfLifeDays != null ? String(product.shelfLifeDays) : '',
    barcodes: [],
  }
}

/** Ошибки сервера `barcodes[2]` → поле формы `barcodes.2.value`. */
function formFieldProblem(problem: Problem): Problem {
  return {
    ...problem,
    ...(problem.errors
      ? { errors: problem.errors.map((error) => ({ ...error, field: error.field.replace(/^barcodes\[(\d+)]$/, 'barcodes.$1.value') })) }
      : {}),
  }
}

function ProductForm({ product }: { product: ProductView | null }) {
  const { t } = useTranslation('catalog')
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const categories = useQuery(categoriesQuery)
  const expiryId = useId()
  const form = useForm<ProductFormValues>({ resolver: zodResolver(productSchema), defaultValues: toValues(product) })
  const barcodes = useFieldArray({ control: form.control, name: 'barcodes' })
  const unitLocked = product !== null && isOwnerProductView(product) && product.unitLocked
  const trackExpiry = useWatch({ control: form.control, name: 'trackExpiry' })

  const save = useMutation({
    mutationFn: (values: ProductFormValues) => {
      const body = {
        name: values.name,
        ...(values.categoryId ? { categoryId: Number(values.categoryId) } : {}),
        unit: values.unit,
        retailPrice: normalizePrice(values.retailPrice),
        trackExpiry: values.trackExpiry,
        ...(values.trackExpiry && values.shelfLifeDays ? { shelfLifeDays: Number(values.shelfLifeDays) } : {}),
      }
      if (product === null) {
        return call<ProductView>(
          api.POST('/api/v1/products', { body: { ...body, barcodes: values.barcodes.map((barcode) => barcode.value) } }),
        )
      }
      return call<ProductView>(
        api.PUT('/api/v1/products/{id}', { params: { path: { id: product.id } }, body: { ...body, version: product.version } }),
      )
    },
    onSuccess: (saved) => {
      queryClient.setQueryData(catalogKeys.product(saved.id), saved)
      void queryClient.invalidateQueries({ queryKey: catalogKeys.products })
      toast.success(product === null ? t('form.created') : t('form.saved'))
      void navigate(`/catalog/products/${saved.id}`)
    },
    onError: (error) => {
      const problem = formFieldProblem(problemOf(error))
      const fields = [
        'name',
        'categoryId',
        'unit',
        'retailPrice',
        'shelfLifeDays',
        ...barcodes.fields.map((_, index) => `barcodes.${index}.value` as const),
      ] as const
      applyServerErrors(problem, form.setError, fields)
    },
  })

  const problem = save.error ? formFieldProblem(problemOf(save.error)) : null
  const fieldNames = ['name', 'categoryId', 'unit', 'retailPrice', 'shelfLifeDays']
  const showGeneralError =
    problem && !(problem.errors ?? []).some((e) => fieldNames.includes(e.field) || e.field.startsWith('barcodes.'))
  const errors = form.formState.errors
  const backTo = product ? `/catalog/products/${product.id}` : '/catalog/products'

  return (
    <form className="mx-auto flex w-full max-w-160 flex-col gap-4 pb-20" noValidate onSubmit={form.handleSubmit((values) => save.mutate(values))}>
      <PageHeader title={product ? t('form.editTitle') : t('form.createTitle')} />
      {showGeneralError && <Alert variant="danger">{problemText(problem)}</Alert>}
      <Section title={t('form.main')}>
        <FormField label={t('form.name')} error={errors.name?.message}>
          <Input autoComplete="off" maxLength={200} {...form.register('name')} />
        </FormField>
        <FormField label={t('form.category')} optional={t('form.optional')} error={errors.categoryId?.message}>
          <CategorySelect control={form.control} noneLabel={t('form.noCategory')} options={categoryOptions(categories.data ?? [])} />
        </FormField>
        <FormField label={t('form.unit')} error={errors.unit?.message} hint={unitLocked ? t('form.unitLocked') : undefined}>
          {unitLocked ? (
            // Заблокированное поле не регистрируется: значение остаётся прежним из defaultValues
            <UnitSelect disabled value={product.unit} onChange={() => undefined} />
          ) : (
            <UnitSelect {...form.register('unit')} />
          )}
        </FormField>
      </Section>
      <Section title={t('form.priceSection')}>
        <FormField label={t('form.retailPrice')} error={errors.retailPrice?.message} hint={product ? t('form.priceHint') : undefined}>
          <Input inputMode="decimal" autoComplete="off" className="tabular-nums" {...form.register('retailPrice')} />
        </FormField>
      </Section>
      <Section title={t('form.expirySection')}>
        <div className="flex items-center gap-2">
          <Controller
            control={form.control}
            name="trackExpiry"
            render={({ field }) => <Switch id={expiryId} checked={field.value} onCheckedChange={field.onChange} />}
          />
          <Label htmlFor={expiryId}>{t('form.trackExpiry')}</Label>
        </div>
        {trackExpiry && (
          <FormField label={t('form.shelfLifeDays')} optional={t('form.optional')} error={errors.shelfLifeDays?.message}>
            <Input inputMode="numeric" autoComplete="off" className="max-w-40 tabular-nums" {...form.register('shelfLifeDays')} />
          </FormField>
        )}
      </Section>
      {product === null && (
        <Section title={t('form.barcodesSection')}>
          {barcodes.fields.map((field, index) => (
            <div key={field.id} className="flex items-start gap-2">
              <div className="flex-1">
                <FormField label={`${t('form.barcode')} ${index + 1}`} error={errors.barcodes?.[index]?.value?.message}>
                  <Input
                    autoComplete="off"
                    spellCheck={false}
                    className="font-mono"
                    maxLength={32}
                    // Сканер вводит код и Enter: Enter не отправляет форму, а добавляет следующее поле
                    onKeyDown={(event) => {
                      if (event.key === 'Enter') {
                        event.preventDefault()
                        if (barcodes.fields.length < 10) barcodes.append({ value: '' })
                      }
                    }}
                    {...form.register(`barcodes.${index}.value`)}
                  />
                </FormField>
              </div>
              <Button
                type="button"
                variant="ghost"
                size="icon"
                className="mt-6"
                aria-label={t('form.removeBarcode', { index: index + 1 })}
                onClick={() => barcodes.remove(index)}
              >
                <X aria-hidden="true" />
              </Button>
            </div>
          ))}
          <p className="text-xs text-muted-foreground">{t('form.barcodesHint')}</p>
          <Button
            type="button"
            variant="outline"
            className="self-start"
            disabled={barcodes.fields.length >= 10}
            onClick={() => barcodes.append({ value: '' })}
          >
            <Plus aria-hidden="true" />
            {t('form.addBarcode')}
          </Button>
        </Section>
      )}
      <div className="fixed inset-x-0 bottom-0 z-10 border-t bg-card px-4 py-3">
        <div className="mx-auto flex max-w-160 justify-end gap-2">
          <Button asChild variant="outline">
            <Link to={backTo}>{t('form.cancel')}</Link>
          </Button>
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? t('form.saving') : t('form.save')}
          </Button>
        </div>
      </div>
    </form>
  )
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card>
      <CardContent className="flex flex-col gap-4 pt-4">
        <h2 className="font-medium">{title}</h2>
        {children}
      </CardContent>
    </Card>
  )
}

function UnitSelect(props: ComponentProps<'select'>) {
  const { t: tc } = useTranslation()
  return (
    <select className={SELECT_CLASS} {...props}>
      {UNITS.map((unit) => (
        <option key={unit} value={unit}>
          {tc(`units.${unit}`)}
        </option>
      ))}
    </select>
  )
}

interface CategorySelectProps extends Omit<ComponentProps<'select'>, 'children' | 'value' | 'onChange' | 'onBlur' | 'name'> {
  control: Control<ProductFormValues>
  noneLabel: string
  options: { id: number; label: string }[]
}

/**
 * Управляемый выбор категории. Категории загружаются позже товара: у неуправляемого select
 * значение сбрасывалось в «Без категории», и при сохранении категория товара терялась.
 */
function CategorySelect({ control, noneLabel, options, ...props }: CategorySelectProps) {
  return (
    <Controller
      control={control}
      name="categoryId"
      render={({ field }) => (
        <select className={SELECT_CLASS} {...props} {...field}>
          <option value="">{noneLabel}</option>
          {options.map((option) => (
            <option key={option.id} value={option.id}>
              {option.label}
            </option>
          ))}
        </select>
      )}
    />
  )
}
