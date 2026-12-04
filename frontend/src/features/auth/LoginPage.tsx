import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import type { LoginResponse } from '@/shared/api/types'
import { homePathFor, useAuth } from '@/shared/auth/useAuth'
import { msg } from '@/shared/forms/messages'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PasswordInput } from '@/shared/ui/password-input'
import { AuthCard } from './AuthCard'
import { loginErrorText } from './loginError'
import { safeNext } from './safeNext'

// На входе формат логина не проверяем: неверный логин — тот же ответ «Неверный логин или пароль»
const schema = z.object({
  login: z.string().trim().min(1, msg.required),
  password: z.string().min(1, msg.required),
})
type Values = z.infer<typeof schema>

/** P01. Вход (FR-001). Уже вошедший пользователь сразу уходит на свой экран. */
export function LoginPage() {
  const { t } = useTranslation('auth')
  const { status, user, sessionExpired, acceptSession } = useAuth()
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const next = safeNext(params.get('next'))

  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { login: '', password: '' } })
  const login = useMutation({
    mutationFn: (values: Values) =>
      call<LoginResponse>(api.POST('/api/v1/auth/login', { body: { login: values.login, password: values.password } })),
    onSuccess: (response) => {
      acceptSession(response)
      navigate(next ?? homePathFor(response.user.role), { replace: true })
    },
    onError: () => form.resetField('password'),
  })

  if (status === 'authenticated' && user && !login.isPending) {
    return <Navigate to={next ?? homePathFor(user.role)} replace />
  }

  const error = login.error ? loginErrorText(problemOf(login.error), t) : null

  return (
    <AuthCard
      title={t('login.title')}
      subtitle={t('login.subtitle')}
      footer={<p className="text-xs text-muted-foreground">{t('login.footer')}</p>}
    >
      <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => login.mutate(values))}>
        {sessionExpired && !error && <Alert variant="info">{t('login.sessionExpired')}</Alert>}
        {error && <Alert variant="danger">{error}</Alert>}
        <FormField label={t('login.login')} error={form.formState.errors.login?.message}>
          <Input autoComplete="username" autoCapitalize="none" spellCheck={false} autoFocus disabled={login.isPending} {...form.register('login')} />
        </FormField>
        <FormField label={t('login.password')} error={form.formState.errors.password?.message}>
          <PasswordInput autoComplete="current-password" disabled={login.isPending} {...form.register('password')} />
        </FormField>
        <Button type="submit" disabled={login.isPending}>
          {login.isPending ? t('login.submitting') : t('login.submit')}
        </Button>
        <Button asChild variant="link">
          <Link to="/register">{t('login.register')}</Link>
        </Button>
      </form>
    </AuthCard>
  )
}
