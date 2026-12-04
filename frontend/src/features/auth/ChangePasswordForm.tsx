import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { LoginResponse } from '@/shared/api/types'
import { useAuth } from '@/shared/auth/useAuth'
import { msg } from '@/shared/forms/messages'
import { passwordSchema } from '@/shared/forms/schemas'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { FormField } from '@/shared/ui/form-field'
import { PasswordInput } from '@/shared/ui/password-input'
import { PasswordRules } from '@/shared/ui/password-rules'

function schemaFor(login: string) {
  return z
    .object({
      currentPassword: z.string().min(1, msg.required),
      newPassword: passwordSchema,
      repeat: z.string().min(1, msg.required),
    })
    .refine((values) => values.newPassword.toLowerCase() !== login.toLowerCase(), {
      path: ['newPassword'],
      message: msg.passwordEqualsLogin,
    })
    .refine((values) => values.newPassword === values.repeat, { path: ['repeat'], message: msg.passwordMismatch })
}
type Values = z.infer<ReturnType<typeof schemaFor>>

const SERVER_FIELDS = ['currentPassword', 'newPassword'] as const

/**
 * Смена своего пароля (FR-007, P01b, P23). Сервер завершает другие сеансы и выдаёт этому браузеру
 * новые токены — пользователь остаётся в системе.
 */
export function ChangePasswordForm({ temporary = false, onDone }: { temporary?: boolean; onDone: () => void }) {
  const { t } = useTranslation('auth')
  const { user, acceptSession } = useAuth()
  const login = user?.login ?? ''
  const form = useForm<Values>({
    resolver: zodResolver(schemaFor(login)),
    defaultValues: { currentPassword: '', newPassword: '', repeat: '' },
  })
  const newPassword = useWatch({ control: form.control, name: 'newPassword' })

  const change = useMutation({
    mutationFn: (values: Values) =>
      call<LoginResponse>(
        api.POST('/api/v1/auth/change-password', {
          body: { currentPassword: values.currentPassword, newPassword: values.newPassword },
        }),
      ),
    onSuccess: (response) => {
      acceptSession(response)
      form.reset()
      onDone()
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, SERVER_FIELDS),
  })

  const problem = change.error ? problemOf(change.error) : null
  const showGeneralError = problem && !(problem.errors ?? []).some((e) => SERVER_FIELDS.some((f) => f === e.field))
  const errors = form.formState.errors

  return (
    <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => change.mutate(values))}>
      {showGeneralError && <Alert variant="danger">{problemText(problem)}</Alert>}
      {/* Скрытое поле логина помогает менеджеру паролей сохранить новый пароль к нужной записи */}
      <input type="text" autoComplete="username" value={login} readOnly hidden />
      <FormField label={temporary ? t('changePassword.currentTemporary') : t('changePassword.current')} error={errors.currentPassword?.message}>
        <PasswordInput autoComplete="current-password" {...form.register('currentPassword')} />
      </FormField>
      <FormField label={t('changePassword.new')} error={errors.newPassword?.message} hint={<PasswordRules password={newPassword} login={login} />}>
        <PasswordInput autoComplete="new-password" {...form.register('newPassword')} />
      </FormField>
      <FormField label={t('changePassword.repeat')} error={errors.repeat?.message}>
        <PasswordInput autoComplete="new-password" {...form.register('repeat')} />
      </FormField>
      <Button type="submit" disabled={change.isPending}>
        {change.isPending ? t('changePassword.submitting') : t('changePassword.submit')}
      </Button>
    </form>
  )
}
