import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus, Repeat } from 'lucide-react'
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
  type RecurringExpenseRequest,
  type RecurringExpenseView,
} from '@/shared/api/types'
import { msg } from '@/shared/forms/messages'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatAmount } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { toast } from '@/shared/ui/toast'
import { amountSchema, selectClass } from './expenseForm'
import { expenseKeys, recurringExpensesQuery } from './expensesApi'

export const RECURRING_TEST_ID = 'recurring-expenses'

type Editing = { mode: 'create' } | { mode: 'edit'; template: RecurringExpenseView }

/**
 * Повторяющиеся расходы (FR-166): шаблон «Аренда, 1-го числа, 20 000,00». Ночная задача в 00:10 создаёт расход
 * в день шаблона; шаблон, созданный после этого дня, начнёт работать со следующего месяца (D-064).
 */
export function RecurringExpensesCard({ categories }: { categories: ExpenseCategoryView[] }) {
  const { t } = useTranslation('expenses')
  const { t: tc } = useTranslation()
  const query = useQuery(recurringExpensesQuery())
  const [editing, setEditing] = useState<Editing | null>(null)
  const queryClient = useQueryClient()
  const deactivate = useMutation({
    mutationFn: (template: RecurringExpenseView) =>
      call<unknown>(api.DELETE('/api/v1/recurring-expenses/{id}', { params: { path: { id: template.id } } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: expenseKeys.recurring })
      toast.success(t('recurring.deactivated'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  return (
    <Card data-testid={RECURRING_TEST_ID}>
      <CardHeader className="flex flex-row flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="flex items-center gap-2 text-lg font-semibold">
            <Repeat className="size-4" aria-hidden="true" />
            {t('recurring.title')}
          </h2>
          <p className="text-sm text-muted-foreground">{t('recurring.description')}</p>
        </div>
        <Button variant="outline" size="sm" onClick={() => setEditing({ mode: 'create' })}>
          <Plus className="size-4" aria-hidden="true" />
          {t('recurring.add')}
        </Button>
      </CardHeader>
      <CardContent className="flex flex-col gap-2">
        {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
        {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
        {query.data && query.data.length === 0 && <p className="text-sm text-muted-foreground">{t('recurring.empty')}</p>}
        {query.data && query.data.length > 0 && (
          <ul className="flex flex-col divide-y">
            {query.data.map((template) => (
              <li key={template.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                <div className={template.active ? 'text-sm' : 'text-sm text-muted-foreground'}>
                  <p className="font-medium">
                    {t('recurring.line', {
                      category: template.categoryName,
                      day: template.dayOfMonth,
                      amount: formatAmount(template.amount),
                    })}
                    {!template.active && <Badge className="ml-2">{t('recurring.inactive')}</Badge>}
                  </p>
                  <p className="text-muted-foreground">
                    {t(`methods.${template.paymentMethod}`)}
                    {template.comment ? ` · ${template.comment}` : ''}
                    {template.lastGeneratedFor
                      ? ` · ${t('recurring.last', { date: formatBusinessDate(template.lastGeneratedFor) })}`
                      : ''}
                  </p>
                </div>
                <div className="flex gap-1">
                  <Button
                    variant="ghost"
                    size="icon"
                    aria-label={t('recurring.edit')}
                    onClick={() => setEditing({ mode: 'edit', template })}
                  >
                    <Pencil className="size-4" aria-hidden="true" />
                  </Button>
                  {template.active && (
                    <Button variant="outline" size="sm" disabled={deactivate.isPending} onClick={() => deactivate.mutate(template)}>
                      {t('recurring.deactivate')}
                    </Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
      {editing && <TemplateDialog editing={editing} categories={categories} onClose={() => setEditing(null)} />}
    </Card>
  )
}

const schema = z.object({
  categoryId: z.string().min(1, { message: msg.required }),
  amount: amountSchema,
  paymentMethod: z.enum(['CASH', 'CARD', 'TRANSFER', 'OTHER']),
  dayOfMonth: z
    .string()
    .trim()
    .refine((value) => /^\d{1,2}$/.test(value) && Number(value) >= 1 && Number(value) <= 28, { message: msg.range }),
  comment: z.string().trim().max(500, { message: msg.range }),
  active: z.boolean(),
})
type Values = z.infer<typeof schema>
const FIELDS = ['categoryId', 'amount', 'paymentMethod', 'dayOfMonth', 'comment'] as const

function toRequest(values: Values): RecurringExpenseRequest {
  return {
    categoryId: Number(values.categoryId),
    amount: values.amount.replace(/\s/g, '').replace(',', '.'),
    paymentMethod: values.paymentMethod,
    dayOfMonth: Number(values.dayOfMonth),
    active: values.active,
    ...(values.comment ? { comment: values.comment } : {}),
  }
}

function TemplateDialog({ editing, categories, onClose }: { editing: Editing; categories: ExpenseCategoryView[]; onClose: () => void }) {
  const { t } = useTranslation('expenses')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const current = editing.mode === 'edit' ? editing.template : null
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      categoryId: current ? String(current.categoryId) : '',
      amount: current?.amount ?? '',
      paymentMethod: current?.paymentMethod ?? 'CASH',
      dayOfMonth: current ? String(current.dayOfMonth) : '1',
      comment: current?.comment ?? '',
      active: current?.active ?? true,
    },
  })
  const save = useMutation({
    mutationFn: (values: Values) =>
      current
        ? call<RecurringExpenseView>(
            api.PUT('/api/v1/recurring-expenses/{id}', {
              params: { path: { id: current.id } },
              body: { ...toRequest(values), version: current.version },
            }),
          )
        : call<RecurringExpenseView>(api.POST('/api/v1/recurring-expenses', { body: toRequest(values) })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: expenseKeys.recurring })
      toast.success(t('recurring.saved'))
      onClose()
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, FIELDS),
  })
  const problem = save.error ? problemOf(save.error) : null
  const errors = form.formState.errors
  const selectable = categories.filter((category) => category.active || category.id === current?.categoryId)

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{current ? t('recurring.editTitle') : t('recurring.createTitle')}</DialogTitle>
        </DialogHeader>
        <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => save.mutate(values))}>
          {problem && !(problem.errors ?? []).some((e) => (FIELDS as readonly string[]).includes(e.field)) && (
            <Alert variant="danger">{problemText(problem)}</Alert>
          )}
          <div className="grid gap-4 sm:grid-cols-2">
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
            <FormField label={t('form.amount')} error={errors.amount?.message}>
              <Input inputMode="decimal" autoComplete="off" maxLength={14} {...form.register('amount')} />
            </FormField>
            <FormField label={t('recurring.day')} error={errors.dayOfMonth?.message}>
              <Input inputMode="numeric" autoComplete="off" maxLength={2} {...form.register('dayOfMonth')} />
            </FormField>
            <FormField label={t('form.method')} error={errors.paymentMethod?.message}>
              <select className={selectClass} {...form.register('paymentMethod')}>
                {EXPENSE_PAYMENT_METHODS.map((method) => (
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
          {current && (
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" className="size-4" {...form.register('active')} />
              {t('recurring.activeLabel')}
            </label>
          )}
          <p className="text-sm text-muted-foreground">{t('recurring.hint')}</p>
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? tc('actions.saving') : tc('actions.save')}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}
