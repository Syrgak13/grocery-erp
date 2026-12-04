import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useAccess } from '@/shared/auth/useAuth'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'

/**
 * Честные заглушки разделов Sprint 1: никаких выдуманных цифр (D-044, принцип «не фабриковать»).
 * Панель владельца показывает шаги «Начало работы», которые уже можно выполнить.
 */
export function DashboardPlaceholder() {
  const { t } = useTranslation()
  const { isOwner } = useAccess()
  if (!isOwner) {
    return <PageHeader title={t('placeholder.todayTitle')} description={t('placeholder.todayDescription')} />
  }
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('placeholder.dashboardTitle')} description={t('placeholder.dashboardDescription')} />
      <Card className="max-w-2xl">
        <CardHeader>
          <h2 className="text-lg font-semibold">{t('placeholder.gettingStarted')}</h2>
        </CardHeader>
        <CardContent>
          <ol className="flex list-decimal flex-col gap-2 pl-5 text-sm">
            <li>
              <Link className="text-primary underline-offset-4 hover:underline" to="/staff">
                {t('placeholder.stepStaff')}
              </Link>
            </li>
            <li>
              <Link className="text-primary underline-offset-4 hover:underline" to="/settings">
                {t('placeholder.stepSettings')}
              </Link>
            </li>
            <li className="text-muted-foreground">{t('placeholder.stepLater')}</li>
          </ol>
        </CardContent>
      </Card>
    </div>
  )
}

export function PosPlaceholder() {
  const { t } = useTranslation()
  return <PageHeader title={t('placeholder.posTitle')} description={t('placeholder.posDescription')} />
}
