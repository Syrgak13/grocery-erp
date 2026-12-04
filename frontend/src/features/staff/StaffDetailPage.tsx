import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { PERMISSION_CODES, type PermissionCode, type StaffView } from '@/shared/api/types'
import { fullNameSchema } from '@/shared/forms/schemas'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { formatInstant } from '@/shared/lib/dates'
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
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { Switch } from '@/shared/ui/switch'
import { toast } from '@/shared/ui/toast'
import { HandoverDialog, type Handover } from './HandoverDialog'
import { StaffStatusBadge } from './StaffStatusBadge'
import { staffKeys, staffQuery } from './staffApi'

/** Карточка сотрудника (P21): имя, дополнительные права, сброс пароля, отключение. */
export function StaffDetailPage() {
  const { t } = useTranslation('staff')
  const { t: tc } = useTranslation()
  const id = Number(useParams().id)
  const valid = Number.isSafeInteger(id) && id > 0
  const query = useQuery({ ...staffQuery(id), enabled: valid })

  const back = (
    <Link to="/staff" className="inline-flex items-center gap-1 text-sm text-primary underline-offset-4 hover:underline">
      <ArrowLeft className="size-4" aria-hidden="true" />
      {t('detail.back')}
    </Link>
  )

  if (!valid || (query.isError && problemOf(query.error).status === 404)) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Alert variant="info">{t('detail.notFound')}</Alert>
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
  if (!query.data) {
    return <p className="text-muted-foreground">{tc('loading')}</p>
  }
  // key: после смены сотрудника форма имени начинается заново
  return <StaffDetail key={query.data.id} user={query.data} back={back} />
}

function StaffDetail({ user, back }: { user: StaffView; back: ReactNode }) {
  const { t } = useTranslation('staff')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const [handover, setHandover] = useState<Handover | null>(null)
  const isStaff = user.role === 'STAFF'

  const applyUpdate = (updated: StaffView) => {
    queryClient.setQueryData(staffKeys.detail(updated.id), updated)
    void queryClient.invalidateQueries({ queryKey: staffKeys.all, exact: true })
  }
  const showError = (error: unknown) => toast.error(problemText(problemOf(error)))

  const permissions = useMutation({
    mutationFn: (next: PermissionCode[]) =>
      call<StaffView>(api.PUT('/api/v1/users/{id}/permissions', { params: { path: { id: user.id } }, body: { permissions: next } })),
    onSuccess: (updated) => {
      applyUpdate(updated)
      toast.success(t('detail.permissionSaved'))
    },
    onError: showError,
  })
  const reset = useMutation({
    mutationFn: () => call<{ temporaryPassword: string }>(api.POST('/api/v1/users/{id}/reset-password', { params: { path: { id: user.id } } })),
    onSuccess: (response) => {
      void queryClient.invalidateQueries({ queryKey: staffKeys.all })
      setHandover({ login: user.login, password: response.temporaryPassword })
      reset.reset()
    },
    onError: showError,
  })
  const toggleActive = useMutation({
    mutationFn: (activate: boolean) =>
      call<StaffView>(
        api.POST(activate ? '/api/v1/users/{id}/activate' : '/api/v1/users/{id}/deactivate', { params: { path: { id: user.id } } }),
      ),
    onSuccess: (updated) => {
      applyUpdate(updated)
      toast.success(updated.active ? t('detail.activated') : t('detail.deactivated'))
    },
    onError: showError,
  })

  const togglePermission = (code: PermissionCode, enabled: boolean) => {
    const next = PERMISSION_CODES.filter((c) => (c === code ? enabled : user.permissions.includes(c)))
    permissions.mutate(next)
  }

  return (
    <div className="flex max-w-2xl flex-col gap-4">
      {back}
      <header className="flex flex-col gap-1">
        <div className="flex flex-wrap items-center gap-2">
          <h1 className="text-2xl font-semibold">{user.fullName}</h1>
          <StaffStatusBadge user={user} />
        </div>
        <p className="text-muted-foreground">
          <span className="font-mono">{user.login}</span> · {tc(`roles.${user.role}`)}
        </p>
        <p className="text-sm text-muted-foreground">
          {t('detail.lastLogin', { value: user.lastLoginAt ? formatInstant(user.lastLoginAt) : tc('dash') })}
          {' · '}
          {t('detail.created', { value: formatInstant(user.createdAt) })}
        </p>
      </header>

      <RenameCard user={user} onRenamed={applyUpdate} />

      <Card>
        <CardHeader>
          <h2 className="text-lg font-semibold">{t('detail.permissionsTitle')}</h2>
          <p className="text-sm text-muted-foreground">{isStaff ? t('detail.permissionsHint') : t('detail.permissionsOwner')}</p>
        </CardHeader>
        {isStaff && (
          <CardContent className="flex flex-col gap-4">
            {PERMISSION_CODES.map((code) => (
              <label key={code} className="flex items-start justify-between gap-4">
                <span className="flex flex-col gap-0.5">
                  <span className="font-medium">{tc(`permissions.${code}.title`)}</span>
                  <span className="text-sm text-muted-foreground">{tc(`permissions.${code}.description`)}</span>
                </span>
                <Switch
                  className="pointer-coarse:mt-1"
                  checked={user.permissions.includes(code)}
                  disabled={permissions.isPending || !user.active}
                  onCheckedChange={(checked) => togglePermission(code, checked)}
                />
              </label>
            ))}
          </CardContent>
        )}
      </Card>

      {isStaff && (
        <Card>
          <CardHeader>
            <h2 className="text-lg font-semibold">{t('detail.access')}</h2>
          </CardHeader>
          <CardContent className="flex flex-wrap gap-2">
            <Confirm
              trigger={t('detail.resetPassword')}
              title={t('detail.resetTitle')}
              description={t('detail.resetDescription')}
              confirm={t('detail.resetConfirm')}
              disabled={!user.active || reset.isPending}
              onConfirm={() => reset.mutate()}
            />
            {user.active ? (
              <Confirm
                trigger={t('detail.deactivate')}
                title={t('detail.deactivateTitle')}
                description={t('detail.deactivateDescription')}
                confirm={t('detail.deactivateConfirm')}
                destructive
                disabled={toggleActive.isPending}
                onConfirm={() => toggleActive.mutate(false)}
              />
            ) : (
              <Button variant="outline" disabled={toggleActive.isPending} onClick={() => toggleActive.mutate(true)}>
                {t('detail.activate')}
              </Button>
            )}
          </CardContent>
        </Card>
      )}
      <HandoverDialog handover={handover} onClose={() => setHandover(null)} />
    </div>
  )
}

const renameSchema = z.object({ fullName: fullNameSchema })

function RenameCard({ user, onRenamed }: { user: StaffView; onRenamed: (user: StaffView) => void }) {
  const { t } = useTranslation('staff')
  const form = useForm<z.infer<typeof renameSchema>>({
    resolver: zodResolver(renameSchema),
    defaultValues: { fullName: user.fullName },
  })
  const rename = useMutation({
    mutationFn: (fullName: string) =>
      call<StaffView>(api.PUT('/api/v1/users/{id}', { params: { path: { id: user.id } }, body: { fullName } })),
    onSuccess: (updated) => {
      onRenamed(updated)
      form.reset({ fullName: updated.fullName })
      toast.success(t('detail.renamed'))
    },
    onError: (error) => {
      const problem = problemOf(error)
      if (!applyServerErrors(problem, form.setError, ['fullName'])) {
        toast.error(problemText(problem))
      }
    },
  })
  return (
    <Card>
      <CardContent className="pt-6">
        <form className="flex flex-col gap-3 sm:flex-row sm:items-end" noValidate onSubmit={form.handleSubmit((v) => rename.mutate(v.fullName))}>
          <div className="flex-1">
            <FormField label={t('detail.rename')} error={form.formState.errors.fullName?.message}>
              <Input autoComplete="off" {...form.register('fullName')} />
            </FormField>
          </div>
          <Button type="submit" variant="outline" disabled={!form.formState.isDirty || rename.isPending}>
            {t('detail.renameSubmit')}
          </Button>
        </form>
      </CardContent>
    </Card>
  )
}

function Confirm(props: {
  trigger: string
  title: string
  description: string
  confirm: string
  destructive?: boolean | undefined
  disabled?: boolean | undefined
  onConfirm: () => void
}) {
  const { t: tc } = useTranslation()
  return (
    <AlertDialog>
      <AlertDialogTrigger asChild>
        <Button variant={props.destructive ? 'destructive' : 'outline'} disabled={props.disabled}>
          {props.trigger}
        </Button>
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogTitle>{props.title}</AlertDialogTitle>
        <AlertDialogDescription>{props.description}</AlertDialogDescription>
        <AlertDialogFooter>
          <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
          <AlertDialogAction destructive={props.destructive} onClick={props.onConfirm}>
            {props.confirm}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
