import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ComponentProps, ReactNode } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerStoreView, type StoreOwnerView, type StoreStaffView, type StoreView, type UpdateStoreRequest } from '@/shared/api/types'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { RadioGroup, RadioGroupItem } from '@/shared/ui/radio-group'
import { toast } from '@/shared/ui/toast'
import { NUMBER_FIELDS, SERVER_FIELDS, settingsSchema, type FormInput, type FormOutput } from './settingsSchema'

const storeKey = ['store'] as const

function toFormValues(view: StoreOwnerView): FormInput {
  return {
    name: view.name,
    address: view.address ?? '',
    phone: view.phone ?? '',
    blockOnExpiryDay: view.blockOnExpiryDay,
    expiryT1Days: view.expiryT1Days,
    expiryT2Days: view.expiryT2Days,
    expiryT3Days: view.expiryT3Days,
    riskWindowDays: view.riskWindowDays,
    staffDiscountLimitPct: view.staffDiscountLimitPct,
    returnWindowDays: view.returnWindowDays,
    defaultLeadTimeDays: view.defaultLeadTimeDays,
    defaultOrderCycleDays: view.defaultOrderCycleDays,
    defaultSafetyDays: view.defaultSafetyDays,
    overdueOrderIgnoreDays: view.overdueOrderIgnoreDays,
  }
}

/** P22. Настройки магазина: OWNER меняет, STAFF видит часть только для чтения (Р7). */
export function SettingsPage() {
  const { t } = useTranslation('settings')
  const { t: tc } = useTranslation()
  const query = useQuery({ queryKey: storeKey, queryFn: () => call<StoreView>(api.GET('/api/v1/store')) })

  return (
    <div className="flex max-w-2xl flex-col gap-4">
      <PageHeader title={t('title')} />
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && (
        <Alert variant="danger">
          {t('loadFailed')} {problemText(problemOf(query.error))}
        </Alert>
      )}
      {query.data &&
        (isOwnerStoreView(query.data) ? (
          <OwnerSettingsForm key={query.data.version} view={query.data} />
        ) : (
          <StaffSettingsView view={query.data} />
        ))}
    </div>
  )
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card>
      <CardHeader>
        <h2 className="text-lg font-semibold">{title}</h2>
      </CardHeader>
      <CardContent className="flex flex-col gap-4">{children}</CardContent>
    </Card>
  )
}

function OwnerSettingsForm({ view }: { view: StoreOwnerView }) {
  const { t } = useTranslation('settings')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const form = useForm<FormInput, unknown, FormOutput>({ resolver: zodResolver(settingsSchema), defaultValues: toFormValues(view) })
  const errors = form.formState.errors

  const save = useMutation({
    mutationFn: (values: FormOutput) =>
      call<StoreOwnerView>(
        api.PUT('/api/v1/store', {
          body: {
            ...values,
            address: values.address || null,
            phone: values.phone || null,
            version: view.version,
          } as UpdateStoreRequest,
        }),
      ),
    onSuccess: (updated) => {
      queryClient.setQueryData(storeKey, updated)
      toast.success(t('saved'))
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, SERVER_FIELDS),
  })
  const problem = save.error ? problemOf(save.error) : null
  const conflict = problem?.code === 'VERSION_CONFLICT'
  const showGeneralError = problem && !conflict && !(problem.errors ?? []).some((e) => SERVER_FIELDS.some((f) => f === e.field))

  const days = (name: (typeof NUMBER_FIELDS)[number], label: string) => (
    <DaysField key={name} label={`${label}, ${t('days')}`} error={errors[name]?.message} {...form.register(name, { valueAsNumber: true })} />
  )

  return (
    <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => save.mutate(values))}>
      {conflict && (
        <Alert variant="warning" className="flex flex-wrap items-center justify-between gap-2">
          <span>{t('conflict')}</span>
          <Button type="button" size="sm" variant="outline" onClick={() => void queryClient.invalidateQueries({ queryKey: storeKey })}>
            {t('reload')}
          </Button>
        </Alert>
      )}
      {showGeneralError && <Alert variant="danger">{problemText(problem)}</Alert>}

      <Section title={t('store.title')}>
        <FormField label={t('store.name')} error={errors.name?.message}>
          <Input {...form.register('name')} />
        </FormField>
        <FormField label={t('store.address')} error={errors.address?.message}>
          <Input {...form.register('address')} />
        </FormField>
        <FormField label={t('store.phone')} error={errors.phone?.message}>
          <Input type="tel" inputMode="tel" {...form.register('phone')} />
        </FormField>
        <p className="text-sm text-muted-foreground">{t('store.fixed')}</p>
      </Section>

      <Section title={t('expiry.title')}>
        <div className="grid gap-4 sm:grid-cols-3">
          {days(FIELD.expiryT1Days, t('expiry.t1'))}
          {days(FIELD.expiryT2Days, t('expiry.t2'))}
          {days(FIELD.expiryT3Days, t('expiry.t3'))}
        </div>
        <Controller
          control={form.control}
          name="blockOnExpiryDay"
          render={({ field }) => (
            <fieldset className="flex flex-col gap-2">
              <legend className="mb-2 text-sm font-medium">{t('expiry.rule')}</legend>
              <RadioGroup value={field.value ? 'block' : 'allow'} onValueChange={(value) => field.onChange(value === 'block')}>
                <div className="flex items-center gap-2">
                  <RadioGroupItem value="allow" id="expiry-allow" />
                  <Label htmlFor="expiry-allow" className="font-normal">
                    {t('expiry.allow')}
                  </Label>
                </div>
                <div className="flex items-center gap-2">
                  <RadioGroupItem value="block" id="expiry-block" />
                  <Label htmlFor="expiry-block" className="font-normal">
                    {t('expiry.block')}
                  </Label>
                </div>
              </RadioGroup>
              <p className="text-xs text-muted-foreground">{t('expiry.ruleHint')}</p>
            </fieldset>
          )}
        />
      </Section>

      <Section title={t('sales.title')}>
        <FormField label={t('sales.discountLimit')} error={errors.staffDiscountLimitPct?.message}>
          <Input inputMode="decimal" className="max-w-32" {...form.register('staffDiscountLimitPct')} />
        </FormField>
        {days(FIELD.returnWindowDays, t('sales.returnWindow'))}
      </Section>

      <Section title={t('replenishment.title')}>
        <div className="grid gap-4 sm:grid-cols-2">
          {days(FIELD.defaultLeadTimeDays, t('replenishment.leadTime'))}
          {days(FIELD.defaultOrderCycleDays, t('replenishment.orderCycle'))}
          {days(FIELD.defaultSafetyDays, t('replenishment.safetyDays'))}
          {days(FIELD.riskWindowDays, t('replenishment.riskWindow'))}
          {days(FIELD.overdueOrderIgnoreDays, t('replenishment.overdueIgnore'))}
        </div>
      </Section>

      <div className="sticky bottom-0 -mx-4 flex justify-end border-t bg-background/95 px-4 py-3">
        <Button type="submit" disabled={save.isPending || !form.formState.isDirty}>
          {save.isPending ? tc('actions.saving') : tc('actions.save')}
        </Button>
      </div>
    </form>
  )
}

function StaffSettingsView({ view }: { view: StoreStaffView }) {
  const { t } = useTranslation('settings')
  const { t: tc } = useTranslation()
  const rows: [string, string][] = [
    [t('store.name'), view.name],
    [t('store.address'), view.address ?? tc('dash')],
    [t('expiry.t1'), `${view.expiryT1Days} ${t('days')}`],
    [t('expiry.t2'), `${view.expiryT2Days} ${t('days')}`],
    [t('expiry.t3'), `${view.expiryT3Days} ${t('days')}`],
    [t('sales.discountLimit'), view.staffDiscountLimitPct.replace('.', ',')],
  ]
  return (
    <>
      <Alert variant="info">{t('readOnly')}</Alert>
      <Card>
        <CardContent className="pt-6">
          <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 text-sm">
            {rows.map(([label, value]) => (
              <div key={label} className="contents">
                <dt className="text-muted-foreground">{label}</dt>
                <dd>{value}</dd>
              </div>
            ))}
          </dl>
          <p className="mt-4 text-sm text-muted-foreground">{t('store.fixed')}</p>
        </CardContent>
      </Card>
    </>
  )
}

const FIELD = Object.fromEntries(NUMBER_FIELDS.map((name) => [name, name])) as { [K in (typeof NUMBER_FIELDS)[number]]: K }

function DaysField({ label, error, ...input }: { label: string; error: string | undefined } & ComponentProps<'input'>) {
  return (
    <FormField label={label} error={error}>
      <Input type="number" inputMode="numeric" className="max-w-32" {...input} />
    </FormField>
  )
}
