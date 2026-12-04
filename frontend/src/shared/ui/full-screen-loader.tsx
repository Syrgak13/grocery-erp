import { useTranslation } from 'react-i18next'

/** Пока идёт тихий refresh при открытии приложения (P01): логотип, без мигания формы входа. */
export function FullScreenLoader() {
  const { t } = useTranslation()
  return (
    <div role="status" aria-live="polite" className="flex min-h-screen flex-col items-center justify-center gap-3">
      <span className="text-lg font-semibold text-primary">{t('app.name')}</span>
      <span className="text-sm text-muted-foreground">{t('loading')}</span>
    </div>
  )
}
