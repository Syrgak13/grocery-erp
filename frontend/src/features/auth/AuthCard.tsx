import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/shared/ui/card'

/** Центрированная карточка 400 px для входа, регистрации и смены пароля (P01). */
export function AuthCard({ title, subtitle, children, footer, wide = false }: {
  title: string
  subtitle?: string | undefined
  children: ReactNode
  footer?: ReactNode
  wide?: boolean
}) {
  const { t } = useTranslation()
  return (
    <main className="flex min-h-screen flex-col items-center justify-center gap-4 p-4">
      <Card className={wide ? 'w-full max-w-lg' : 'w-full max-w-[400px]'}>
        <CardHeader>
          <p className="text-sm font-medium text-primary">{t('app.name')}</p>
          <CardTitle>{title}</CardTitle>
          {subtitle && <CardDescription>{subtitle}</CardDescription>}
        </CardHeader>
        <CardContent>{children}</CardContent>
      </Card>
      {footer}
    </main>
  )
}
