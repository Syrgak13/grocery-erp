import { useTranslation } from 'react-i18next'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/shared/ui/card'

/**
 * Стартовая страница Sprint 0. Честно сообщает, что вход появится позже,
 * и не показывает никаких демонстрационных цифр.
 */
export function StartPage() {
  const { t } = useTranslation()
  return (
    <main className="flex min-h-screen items-center justify-center p-4">
      <Card className="w-full max-w-lg">
        <CardHeader>
          <p className="text-sm font-medium text-primary">{t('app.name')}</p>
          <CardTitle>{t('start.title')}</CardTitle>
          <CardDescription>{t('start.description')}</CardDescription>
        </CardHeader>
        <CardContent>
          <p className="inline-flex rounded-md bg-info-bg px-2 py-1 text-xs font-medium text-info-fg">
            {t('start.status')}
          </p>
        </CardContent>
      </Card>
    </main>
  )
}
