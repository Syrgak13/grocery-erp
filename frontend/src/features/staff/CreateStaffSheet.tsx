import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { StaffView } from '@/shared/api/types'
import { msg } from '@/shared/forms/messages'
import { fullNameSchema, loginSchema, passwordSchema } from '@/shared/forms/schemas'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import type { Handover } from './HandoverDialog'
import { generateTemporaryPassword, staffKeys } from './staffApi'

const schema = z
  .object({ fullName: fullNameSchema, login: loginSchema, temporaryPassword: passwordSchema })
  .refine((values) => values.temporaryPassword.toLowerCase() !== values.login.trim().toLowerCase(), {
    path: ['temporaryPassword'],
    message: msg.passwordEqualsLogin,
  })
type Values = z.infer<typeof schema>

const SERVER_FIELDS = ['fullName', 'login', 'temporaryPassword'] as const

/** Создание сотрудника (P21, FR-013): выезжающая панель, затем экран «Передайте сотруднику». */
export function CreateStaffSheet({
  open,
  onOpenChange,
  onCreated,
}: {
  open: boolean
  onOpenChange: (open: boolean) => void
  onCreated: (handover: Handover) => void
}) {
  const { t } = useTranslation('staff')
  const queryClient = useQueryClient()
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { fullName: '', login: '', temporaryPassword: '' },
  })

  const create = useMutation({
    mutationFn: (values: Values) =>
      call<StaffView>(
        api.POST('/api/v1/users', {
          body: {
            fullName: values.fullName,
            login: values.login.trim().toLowerCase(),
            temporaryPassword: values.temporaryPassword,
          },
        }),
      ),
    onSuccess: (created, values) => {
      void queryClient.invalidateQueries({ queryKey: staffKeys.all })
      form.reset()
      onOpenChange(false)
      onCreated({ login: created.login, password: values.temporaryPassword })
      // Временный пароль не задерживается в кэше мутаций: он показывается один раз
      create.reset()
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, SERVER_FIELDS),
  })

  const problem = create.error ? problemOf(create.error) : null
  const showGeneralError = problem && !(problem.errors ?? []).some((e) => SERVER_FIELDS.some((f) => f === e.field))
  const errors = form.formState.errors

  return (
    <Dialog
      open={open}
      onOpenChange={(value) => {
        if (!value) create.reset()
        onOpenChange(value)
      }}
    >
      <DialogContent side="right">
        <DialogHeader>
          <DialogTitle>{t('create.title')}</DialogTitle>
          <DialogDescription>{t('create.description')}</DialogDescription>
        </DialogHeader>
        <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => create.mutate(values))}>
          {showGeneralError && <Alert variant="danger">{problemText(problem)}</Alert>}
          <FormField label={t('create.fullName')} error={errors.fullName?.message}>
            <Input autoComplete="off" {...form.register('fullName')} />
          </FormField>
          <FormField label={t('create.login')} error={errors.login?.message}>
            <Input autoComplete="off" autoCapitalize="none" spellCheck={false} {...form.register('login')} />
          </FormField>
          <FormField label={t('create.password')} error={errors.temporaryPassword?.message}>
            <Input autoComplete="off" spellCheck={false} className="font-mono" {...form.register('temporaryPassword')} />
          </FormField>
          <Button
            type="button"
            variant="outline"
            onClick={() => form.setValue('temporaryPassword', generateTemporaryPassword(), { shouldValidate: true })}
          >
            {t('create.generate')}
          </Button>
          <Button type="submit" disabled={create.isPending}>
            {create.isPending ? t('create.submitting') : t('create.submit')}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}
