import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { Pencil, Plus, Tags, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import {
  EXPENSE_PAYMENT_METHODS,
  type ExpenseCategoryView,
  type ExpensePaymentMethod,
  type ExpenseRequest,
  type ExpenseView,
} from '@/shared/api/types'
import { msg } from '@/shared/forms/messages'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { formatBusinessDate, todayBusinessDate } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogTitle,
} from '@/shared/ui/alert-dialog'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { expenseCategoriesQuery, expenseKeys, expensesQuery, type ExpenseFilters } from './expensesApi'

const selectClass = 'h-10 rounded-md border border-input bg-card px-3 text-sm'

type Editing = { mode: 'create' } | { mode: 'edit'; expense: ExpenseView }

/** Расходы (FR-161–FR-165): только OWNER. Итоги по категориям — за весь выбранный период. */
export function ExpensesPage() {
  const { t } = useTranslation('expenses')
  const { t: tc } = useTranslation()
  const [filters, setFilters] = useState<ExpenseFilters>({})
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState<Editing | null>(null)
  const [deleting, setDeleting] = useState<ExpenseView | null>(null)
  const [categoriesOpen, setCategoriesOpen] = useState(false)
  const list = useQuery(expensesQuery(filters, page))
  const categories = useQuery(expenseCategoriesQuery())
  const queryClient = useQueryClient()
  const data = list.data
  const change = (patch: ExpenseFilters) => {
    setFilters((current) => ({ ...current, ...patch }))
    setPage(0)
  }

  const remove = useMutation({
    mutationFn: (expense: ExpenseView) =>
      call<unknown>(api.DELETE('/api/v1/expenses/{id}', { params: { path: { id: expense.id } } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: expenseKeys.all })
      toast.success(t('deleted'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
    onSettled: () => setDeleting(null),
  })

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('title')}
        description={t('description')}
        actions={
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={() => setCategoriesOpen(true)}>
              <Tags className="size-4" aria-hidden="true" />
              {t('categories.open')}
            </Button>
            <Button onClick={() => setEditing({ mode: 'create' })}>
              <Plus className="size-4" aria-hidden="true" />
              {t('add')}
            </Button>
          </div>
        }
      />
      <div className="flex flex-wrap items-end gap-3">
        <FormField label={t('filters.from')}>
          <Input type="date" value={filters.from ?? ''} onChange={(event) => change({ from: event.target.value || undefined })} />
        </FormField>
        <FormField label={t('filters.to')}>
          <Input type="date" value={filters.to ?? ''} onChange={(event) => change({ to: event.target.value || undefined })} />
        </FormField>
        <FormField label={t('filters.category')}>
          <select
            className={selectClass}
            value={filters.categoryId ?? ''}
            onChange={(event) => change({ categoryId: event.target.value ? Number(event.target.value) : undefined })}
          >
            <option value="">{t('filters.anyCategory')}</option>
            {(categories.data ?? []).map((category) => (
              <option key={category.id} value={category.id}>
                {category.name}
              </option>
            ))}
          </select>
        </FormField>
      </div>
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && <Alert variant="danger">{problemText(problemOf(list.error))}</Alert>}
      {data && (
        <Card>
          <CardContent className="flex flex-col gap-3 pt-4">
            <p className="text-sm text-muted-foreground">
              {t('period', { from: formatBusinessDate(data.from), to: formatBusinessDate(data.to) })}
            </p>
            <p className="text-2xl font-semibold tabular-nums" data-testid="expenses-total">
              {formatMoney(data.total)}
            </p>
            {data.byCategory.length > 0 && (
              <ul className="grid gap-1 text-sm sm:grid-cols-2" aria-label={t('byCategory')}>
                {data.byCategory.map((item) => (
                  <li key={item.categoryId} className="flex justify-between gap-2">
                    <span>{item.name}</span>
                    <span className="tabular-nums">{formatAmount(item.amount)}</span>
                  </li>
                ))}
              </ul>
            )}
          </CardContent>
        </Card>
      )}
      {data && data.items.length === 0 && <Alert variant="info">{t('empty')}</Alert>}
      {data && data.items.length > 0 && (
        <>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('columns.date')}</TableHead>
                  <TableHead>{t('columns.category')}</TableHead>
                  <TableHead>{t('columns.method')}</TableHead>
                  <TableHead>{t('columns.comment')}</TableHead>
                  <TableHead className="text-right">{t('columns.amount')}</TableHead>
                  <TableHead className="w-24">
                    <span className="sr-only">{tc('actions.label')}</span>
                  </TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((expense) => (
                  <TableRow key={expense.id}>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatBusinessDate(expense.expenseDate)}</TableCell>
                    <TableCell>{expense.categoryName}</TableCell>
                    <TableCell>{t(`methods.${expense.paymentMethod}`)}</TableCell>
                    <TableCell className="max-w-xs truncate">{expense.comment ?? tc('dash')}</TableCell>
                    <TableCell className="text-right font-medium tabular-nums">{formatAmount(expense.amount)}</TableCell>
                    <TableCell>
                      <div className="flex justify-end gap-1">
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={t('edit')}
                          onClick={() => setEditing({ mode: 'edit', expense })}
                        >
                          <Pencil className="size-4" aria-hidden="true" />
                        </Button>
                        <Button variant="ghost" size="icon" aria-label={t('delete')} onClick={() => setDeleting(expense)}>
                          <Trash2 className="size-4" aria-hidden="true" />
                        </Button>
                      </div>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          {data.totalPages > 1 && (
            <nav className="flex items-center justify-between gap-2">
              <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
                {t('prev')}
              </Button>
              <span className="text-sm text-muted-foreground">{t('page', { page: page + 1, total: data.totalPages })}</span>
              <Button variant="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>
                {t('next')}
              </Button>
            </nav>
          )}
        </>
      )}
      {editing && <ExpenseDialog editing={editing} categories={categories.data ?? []} onClose={() => setEditing(null)} />}
      {categoriesOpen && <CategoriesDialog categories={categories.data ?? []} onClose={() => setCategoriesOpen(false)} />}
      <AlertDialog open={deleting !== null} onOpenChange={(open) => !open && setDeleting(null)}>
        <AlertDialogContent>
          <AlertDialogTitle>{t('deleteTitle')}</AlertDialogTitle>
          <AlertDialogDescription>{t('deleteDescription')}</AlertDialogDescription>
          <AlertDialogFooter>
            <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => deleting && remove.mutate(deleting)}>{t('delete')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}

const MAX_AMOUNT = new Big('10000000')

/** AC-EXPN-01: > 0 и ≤ 10 000 000,00, не больше 2 знаков; сервер проверяет снова. */
const amountSchema = z
  .string()
  .trim()
  .min(1, { message: msg.required })
  .refine(
    (value) => {
      const text = value.replace(/\s/g, '').replace(',', '.')
      if (!/^\d{1,8}(\.\d{1,2})?$/.test(text)) return false
      const amount = new Big(text)
      return amount.gt(0) && amount.lte(MAX_AMOUNT)
    },
    { message: 'errors:VALIDATION_AMOUNT' },
  )

const schema = z.object({
  expenseDate: z.string().min(1, { message: msg.required }),
  categoryId: z.string().min(1, { message: msg.required }),
  amount: amountSchema,
  paymentMethod: z.enum(['CASH', 'CARD', 'TRANSFER', 'OTHER']),
  comment: z.string().trim().max(500, { message: msg.range }),
})
type Values = z.infer<typeof schema>
const FIELDS = ['expenseDate', 'categoryId', 'amount', 'paymentMethod', 'comment'] as const

function toRequest(values: Values): ExpenseRequest {
  return {
    expenseDate: values.expenseDate,
    categoryId: Number(values.categoryId),
    amount: values.amount.replace(/\s/g, '').replace(',', '.'),
    paymentMethod: values.paymentMethod,
    ...(values.comment ? { comment: values.comment } : {}),
  }
}

function ExpenseDialog({ editing, categories, onClose }: { editing: Editing; categories: ExpenseCategoryView[]; onClose: () => void }) {
  const { t } = useTranslation('expenses')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const current = editing.mode === 'edit' ? editing.expense : null
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      expenseDate: current?.expenseDate ?? todayBusinessDate(),
      categoryId: current ? String(current.categoryId) : '',
      amount: current?.amount ?? '',
      paymentMethod: current?.paymentMethod ?? 'CASH',
      comment: current?.comment ?? '',
    },
  })
  const save = useMutation({
    mutationFn: (values: Values) =>
      current
        ? call<ExpenseView>(
            api.PUT('/api/v1/expenses/{id}', {
              params: { path: { id: current.id } },
              body: { ...toRequest(values), version: current.version },
            }),
          )
        : call<ExpenseView>(api.POST('/api/v1/expenses', { body: toRequest(values) })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: expenseKeys.all })
      toast.success(t('saved'))
      onClose()
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, FIELDS),
  })
  const problem = save.error ? problemOf(save.error) : null
  const errors = form.formState.errors
  // Архивную категорию выбрать нельзя, кроме уже стоящей у изменяемого расхода
  const selectable = categories.filter((category) => category.active || category.id === current?.categoryId)

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{current ? t('form.editTitle') : t('form.createTitle')}</DialogTitle>
        </DialogHeader>
        <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => save.mutate(values))}>
          {problem && !(problem.errors ?? []).some((e) => (FIELDS as readonly string[]).includes(e.field)) && (
            <Alert variant="danger">{problemText(problem)}</Alert>
          )}
          <div className="grid gap-4 sm:grid-cols-2">
            <FormField label={t('form.date')} error={errors.expenseDate?.message}>
              <Input type="date" max={todayBusinessDate()} {...form.register('expenseDate')} />
            </FormField>
            <FormField label={t('form.amount')} error={errors.amount?.message}>
              <Input inputMode="decimal" autoComplete="off" maxLength={14} {...form.register('amount')} />
            </FormField>
            <FormField label={t('form.category')} error={errors.categoryId?.message}>
              <select className={selectClass} {...form.register('categoryId')}>
                <option value="">{t('form.chooseCategory')}</option>
                {selectable.map((category) => (
                  <option key={category.id} value={category.id}>
                    {category.name}
                  </option>
                ))}
              </select>
            </FormField>
            <FormField label={t('form.method')} error={errors.paymentMethod?.message}>
              <select className={selectClass} {...form.register('paymentMethod')}>
                {EXPENSE_PAYMENT_METHODS.map((method: ExpensePaymentMethod) => (
                  <option key={method} value={method}>
                    {t(`methods.${method}`)}
                  </option>
                ))}
              </select>
            </FormField>
          </div>
          <FormField label={t('form.comment')} optional={t('form.optional')} error={errors.comment?.message}>
            <Input autoComplete="off" maxLength={500} {...form.register('comment')} />
          </FormField>
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? tc('actions.saving') : tc('actions.save')}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}

const categorySchema = z.object({
  name: z.string().trim().min(1, { message: msg.required }).max(60, { message: msg.range }),
})
type CategoryValues = z.infer<typeof categorySchema>

/** FR-162: стандартные категории неизменяемы; свою можно добавить и убрать в архив (прошлые расходы её сохраняют). */
function CategoriesDialog({ categories, onClose }: { categories: ExpenseCategoryView[]; onClose: () => void }) {
  const { t } = useTranslation('expenses')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const form = useForm<CategoryValues>({ resolver: zodResolver(categorySchema), defaultValues: { name: '' } })
  const refresh = () => void queryClient.invalidateQueries({ queryKey: expenseKeys.all })
  const create = useMutation({
    mutationFn: (values: CategoryValues) =>
      call<ExpenseCategoryView>(api.POST('/api/v1/expense-categories', { body: { name: values.name } })),
    onSuccess: () => {
      refresh()
      form.reset({ name: '' })
      toast.success(t('categories.created'))
    },
    onError: (error) => {
      if (!applyServerErrors(problemOf(error), form.setError, ['name'])) toast.error(problemText(problemOf(error)))
    },
  })
  const toggle = useMutation({
    mutationFn: (category: ExpenseCategoryView) =>
      category.active
        ? call<ExpenseCategoryView>(api.DELETE('/api/v1/expense-categories/{id}', { params: { path: { id: category.id } } }))
        : call<ExpenseCategoryView>(
            api.PUT('/api/v1/expense-categories/{id}', {
              params: { path: { id: category.id } },
              body: { active: true, version: category.version },
            }),
          ),
    onSuccess: refresh,
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('categories.title')}</DialogTitle>
        </DialogHeader>
        <ul className="flex flex-col gap-2">
          {categories.map((category) => (
            <li key={category.id} className="flex items-center justify-between gap-2">
              <span className={category.active ? '' : 'text-muted-foreground line-through'}>{category.name}</span>
              {category.system ? (
                <Badge>{t('categories.system')}</Badge>
              ) : (
                <Button variant="outline" size="sm" disabled={toggle.isPending} onClick={() => toggle.mutate(category)}>
                  {category.active ? t('categories.archive') : t('categories.restore')}
                </Button>
              )}
            </li>
          ))}
        </ul>
        <form className="flex items-end gap-2" noValidate onSubmit={form.handleSubmit((values) => create.mutate(values))}>
          <div className="flex-1">
            <FormField label={t('categories.newName')} error={form.formState.errors.name?.message}>
              <Input autoComplete="off" maxLength={60} {...form.register('name')} />
            </FormField>
          </div>
          <Button type="submit" disabled={create.isPending}>
            {tc('actions.save')}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}
