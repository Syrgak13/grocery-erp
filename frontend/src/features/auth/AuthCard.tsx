import type { ReactNode } from 'react'
import { Check, ShoppingBasket } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/shared/ui/card'

/**
 * Экран входа, регистрации и смены пароля (P01): на широком экране слева тёмная панель с брендом
 * и тем, что умеет система (D-066), справа карточка формы 400 px; палитра «Свежий рынок». На телефоне — только форма.
 */
export function AuthCard({ title, subtitle, children, footer, wide = false }: {
  title: string
  subtitle?: string | undefined
  children: ReactNode
  footer?: ReactNode
  wide?: boolean
}) {
  const { t } = useTranslation()
  const points = [t('authHero.point1'), t('authHero.point2'), t('authHero.point3')]
  return (
    <main className="grid min-h-screen lg:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
      <section className="relative hidden overflow-hidden bg-primary-soft p-12 lg:flex lg:flex-col lg:justify-between">
        <span className="pointer-events-none absolute -right-24 -top-24 size-80 rounded-full bg-accent" aria-hidden="true" />
        <span className="pointer-events-none absolute -bottom-56 -left-24 size-96 rounded-full border-[48px] border-primary/15" aria-hidden="true" />
        <p className="relative flex items-center gap-3 text-xl font-extrabold tracking-tight">
          <span className="flex size-10 items-center justify-center rounded-xl bg-primary text-primary-foreground" aria-hidden="true">
            <ShoppingBasket className="size-5" />
          </span>
          {t('app.name')}
        </p>
        <div className="relative flex max-w-md flex-col gap-8">
          <p className="text-4xl font-extrabold leading-tight tracking-tight">{t('authHero.title')}</p>
          <ul className="flex flex-col gap-4 text-muted-foreground">
            {points.map((point) => (
              <li key={point} className="flex gap-3">
                <span className="mt-0.5 flex size-6 shrink-0 items-center justify-center rounded-full bg-primary text-primary-foreground" aria-hidden="true">
                  <Check className="size-4" />
                </span>
                {point}
              </li>
            ))}
          </ul>
        </div>
        <p className="relative text-sm text-muted-foreground">{t('authHero.footer')}</p>
      </section>
      <div className="flex flex-col items-center justify-center gap-4 p-4 sm:p-8">
        <Card className={wide ? 'w-full max-w-lg' : 'w-full max-w-[400px]'}>
          <CardHeader>
            <p className="text-sm font-semibold text-primary">{t('app.name')}</p>
            <CardTitle>{title}</CardTitle>
            {subtitle && <CardDescription>{subtitle}</CardDescription>}
          </CardHeader>
          <CardContent>{children}</CardContent>
        </Card>
        {footer}
      </div>
    </main>
  )
}
