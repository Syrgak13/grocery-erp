import { useTranslation } from 'react-i18next'
import { Button } from '@/shared/ui/button'

/** Последний рубеж: непредвиденная ошибка рендера. Подробности — только в консоли разработчика. */
export function RootErrorBoundary() {
  const { t } = useTranslation()
  return (
    <main role="alert" className="flex min-h-screen flex-col items-center justify-center gap-4 p-4 text-center">
      <h1 className="text-2xl font-semibold">{t('error.title')}</h1>
      <p className="max-w-prose text-muted-foreground">{t('error.description')}</p>
      <Button onClick={() => window.location.reload()}>{t('error.reload')}</Button>
    </main>
  )
}
