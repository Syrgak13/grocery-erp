import { Lock } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { Button } from './button'

/** Страница 403 (P26): без единого байта данных раздела — сервер их и не отдаст (FR-004). */
export function ForbiddenState() {
  const { t } = useTranslation()
  return (
    <section className="flex flex-col items-center gap-3 py-16 text-center">
      <Lock className="size-10 text-muted-foreground" aria-hidden="true" />
      <h1 className="text-2xl font-semibold">{t('forbidden.title')}</h1>
      <p className="max-w-prose text-muted-foreground">{t('forbidden.description')}</p>
      <Button asChild variant="outline">
        <Link to="/">{t('notFound.home')}</Link>
      </Button>
    </section>
  )
}
