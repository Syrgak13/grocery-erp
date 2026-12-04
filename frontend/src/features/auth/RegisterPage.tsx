import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { Controller, useForm, useWatch } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, Navigate, useNavigate } from 'react-router'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { LoginResponse } from '@/shared/api/types'
import { homePathFor, useAuth } from '@/shared/auth/useAuth'
import { msg, translateMessage as translate } from '@/shared/forms/messages'
import { fullNameSchema, loginSchema, passwordSchema } from '@/shared/forms/schemas'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PasswordInput } from '@/shared/ui/password-input'
import { PasswordRules } from '@/shared/ui/password-rules'
import { AuthCard } from './AuthCard'

const schema = z
  .object({
    storeName: z.string().trim().min(1, msg.required).max(120, msg.storeNameLength),
    address: z.string().trim().max(300, msg.range),
    ownerFullName: fullNameSchema,
    login: loginSchema,
    password: passwordSchema,
    passwordRepeat: z.string().min(1, msg.required),
    inviteCode: z.string().trim().max(200, msg.range),
    acceptTerms: z.boolean().refine((value) => value, msg.acceptTerms),
  })
  .refine((values) => values.password.toLowerCase() !== values.login.trim().toLowerCase(), {
    path: ['password'],
    message: msg.passwordEqualsLogin,
  })
  .refine((values) => values.password === values.passwordRepeat, { path: ['passwordRepeat'], message: msg.passwordMismatch })
type Values = z.infer<typeof schema>

const SERVER_FIELDS = ['storeName', 'address', 'ownerFullName', 'login', 'password', 'inviteCode', 'acceptTerms'] as const

/** P01a. Регистрация магазина (FR-009): после успеха — сразу вход и панель владельца. */
export function RegisterPage() {
  const { t } = useTranslation('auth')
  const { status, user, acceptSession } = useAuth()
  const navigate = useNavigate()
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      storeName: '',
      address: '',
      ownerFullName: '',
      login: '',
      password: '',
      passwordRepeat: '',
      inviteCode: '',
      acceptTerms: false,
    },
  })
  const [password, loginValue] = useWatch({ control: form.control, name: ['password', 'login'] })

  const register = useMutation({
    mutationFn: (values: Values) =>
      call<LoginResponse>(
        api.POST('/api/v1/stores/register', {
          body: {
            storeName: values.storeName,
            ...(values.address ? { address: values.address } : {}),
            ownerFullName: values.ownerFullName,
            login: values.login.trim().toLowerCase(),
            password: values.password,
            ...(values.inviteCode ? { inviteCode: values.inviteCode } : {}),
            acceptTerms: values.acceptTerms,
          },
        }),
      ),
    onSuccess: (response) => {
      acceptSession(response)
      navigate(homePathFor(response.user.role), { replace: true })
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, SERVER_FIELDS),
  })

  if (status === 'authenticated' && user && !register.isPending && !register.isSuccess) {
    return <Navigate to={homePathFor(user.role)} replace />
  }

  const problem = register.error ? problemOf(register.error) : null
  const showGeneralError = problem && !(problem.errors ?? []).some((e) => SERVER_FIELDS.some((f) => f === e.field))
  const errors = form.formState.errors
  const optional = t('register.optional')

  return (
    <AuthCard
      wide
      title={t('register.title')}
      subtitle={t('register.subtitle')}
      footer={
        <Link to="/login" className="text-sm text-primary underline-offset-4 hover:underline">
          {t('register.haveAccount')}
        </Link>
      }
    >
      <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => register.mutate(values))}>
        {showGeneralError && <Alert variant="danger">{problemText(problem)}</Alert>}
        <FormField label={t('register.storeName')} error={errors.storeName?.message}>
          <Input autoComplete="organization" {...form.register('storeName')} />
        </FormField>
        <FormField label={t('register.address')} optional={optional} error={errors.address?.message}>
          <Input autoComplete="street-address" {...form.register('address')} />
        </FormField>
        <p className="text-sm text-muted-foreground">{t('register.fixed')}</p>
        <FormField label={t('register.ownerFullName')} error={errors.ownerFullName?.message}>
          <Input autoComplete="name" {...form.register('ownerFullName')} />
        </FormField>
        <FormField label={t('register.login')} error={errors.login?.message}>
          <Input autoComplete="username" autoCapitalize="none" spellCheck={false} {...form.register('login')} />
        </FormField>
        <FormField label={t('register.password')} error={errors.password?.message} hint={<PasswordRules password={password} login={loginValue} />}>
          <PasswordInput autoComplete="new-password" {...form.register('password')} />
        </FormField>
        <FormField label={t('register.passwordRepeat')} error={errors.passwordRepeat?.message}>
          <PasswordInput autoComplete="new-password" {...form.register('passwordRepeat')} />
        </FormField>
        <FormField label={t('register.inviteCode')} optional={optional} hint={t('register.inviteCodeHint')} error={errors.inviteCode?.message}>
          <Input autoComplete="off" {...form.register('inviteCode')} />
        </FormField>
        <Controller
          control={form.control}
          name="acceptTerms"
          render={({ field, fieldState }) => (
            <div className="flex flex-col gap-1">
              <label className="flex items-start gap-2 text-sm">
                <input
                  type="checkbox"
                  className="mt-0.5 size-4 accent-primary"
                  checked={field.value}
                  onChange={(event) => field.onChange(event.target.checked)}
                  onBlur={field.onBlur}
                  aria-invalid={fieldState.error ? true : undefined}
                />
                {t('register.acceptTerms')}
              </label>
              {fieldState.error?.message && <FieldMessage message={fieldState.error.message} />}
            </div>
          )}
        />
        <Button type="submit" disabled={register.isPending}>
          {register.isPending ? t('register.submitting') : t('register.submit')}
        </Button>
      </form>
    </AuthCard>
  )
}

function FieldMessage({ message }: { message: string }) {
  return <p className="text-xs text-destructive">{translate(message)}</p>
}
