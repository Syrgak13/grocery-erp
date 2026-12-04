import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { PERMISSION_CODES } from '@/shared/api/types'
import { useAuth } from '@/shared/auth/useAuth'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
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
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogTrigger } from '@/shared/ui/dialog'
import { PageHeader } from '@/shared/ui/page-header'
import { toast } from '@/shared/ui/toast'
import { ChangePasswordForm } from './ChangePasswordForm'

/** P23. Профиль (вместо «Языковых настроек», D-026): свои данные, пароль, сеансы, форматы. */
export function ProfilePage() {
  const { t } = useTranslation('auth')
  const { t: tc } = useTranslation()
  const { user, logout } = useAuth()
  const [passwordOpen, setPasswordOpen] = useState(false)
  if (!user) return null

  const permissions = user.role === 'OWNER' ? [] : PERMISSION_CODES.filter((code) => user.permissions.includes(code))

  return (
    <div className="mx-auto flex max-w-2xl flex-col gap-4">
      <PageHeader title={t('profile.title')} />
      <Card>
        <CardHeader>
          <h2 className="text-lg font-semibold">{t('profile.info')}</h2>
        </CardHeader>
        <CardContent>
          <dl className="grid grid-cols-[max-content_1fr] gap-x-6 gap-y-2 text-sm">
            <dt className="text-muted-foreground">{t('profile.fullName')}</dt>
            <dd>{user.fullName}</dd>
            <dt className="text-muted-foreground">{t('profile.login')}</dt>
            <dd>{user.login}</dd>
            <dt className="text-muted-foreground">{t('profile.role')}</dt>
            <dd>{tc(`roles.${user.role}`)}</dd>
            <dt className="text-muted-foreground">{t('profile.store')}</dt>
            <dd>{user.store.name}</dd>
            {user.role === 'STAFF' && (
              <>
                <dt className="text-muted-foreground">{t('profile.permissions')}</dt>
                <dd>
                  {permissions.length === 0 ? (
                    t('profile.noPermissions')
                  ) : (
                    <ul className="flex flex-col gap-1">
                      {permissions.map((code) => (
                        <li key={code}>{tc(`permissions.${code}.title`)}</li>
                      ))}
                    </ul>
                  )}
                </dd>
              </>
            )}
          </dl>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <h2 className="text-lg font-semibold">{t('profile.passwordSection')}</h2>
          <p className="text-sm text-muted-foreground">{t('profile.passwordHint')}</p>
        </CardHeader>
        <CardContent>
          <Dialog open={passwordOpen} onOpenChange={setPasswordOpen}>
            <DialogTrigger asChild>
              <Button variant="outline">{t('profile.changePassword')}</Button>
            </DialogTrigger>
            <DialogContent>
              <DialogHeader>
                <DialogTitle>{t('changePassword.title')}</DialogTitle>
                <DialogDescription>{t('profile.passwordHint')}</DialogDescription>
              </DialogHeader>
              <ChangePasswordForm
                onDone={() => {
                  setPasswordOpen(false)
                  toast.success(t('changePassword.done'))
                }}
              />
            </DialogContent>
          </Dialog>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <h2 className="text-lg font-semibold">{t('profile.sessions')}</h2>
          <p className="text-sm text-muted-foreground">{t('profile.sessionsHint')}</p>
        </CardHeader>
        <CardContent>
          <AlertDialog>
            <AlertDialogTrigger asChild>
              <Button variant="outline">{tc('shell.logoutAll')}</Button>
            </AlertDialogTrigger>
            <AlertDialogContent>
              <AlertDialogTitle>{tc('shell.logoutAllTitle')}</AlertDialogTitle>
              <AlertDialogDescription>{tc('shell.logoutAllDescription')}</AlertDialogDescription>
              <AlertDialogFooter>
                <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
                <AlertDialogAction destructive onClick={() => void logout(true)}>
                  {tc('shell.logoutAllConfirm')}
                </AlertDialogAction>
              </AlertDialogFooter>
            </AlertDialogContent>
          </AlertDialog>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <h2 className="text-lg font-semibold">{tc('formats.title')}</h2>
        </CardHeader>
        <CardContent className="flex flex-col gap-1 text-sm">
          <p>{tc('formats.language')}</p>
          <p>
            {tc('formats.examples', {
              money: formatMoney('1234.56'),
              date: formatBusinessDate('2026-11-26'),
              time: '23:30',
              quantity: `${formatQuantityNumber('1.25', 'KG')} ${tc('units.KG')}`,
            })}
          </p>
          <p>{tc('formats.timeZone')}</p>
          <p className="text-muted-foreground">{tc('formats.hint')}</p>
        </CardContent>
      </Card>
    </div>
  )
}
