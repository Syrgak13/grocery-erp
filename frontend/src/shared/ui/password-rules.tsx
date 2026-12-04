import { Check, Circle } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { codePointLength, PASSWORD_MAX, PASSWORD_MIN } from '@/shared/forms/schemas'

/** Правила пароля списком с отметками (P01b); проверку по списку распространённых делает сервер. */
export function PasswordRules({ password, login }: { password: string; login?: string }) {
  const { t } = useTranslation()
  const length = codePointLength(password)
  const rules = [
    { key: 'length', ok: length >= PASSWORD_MIN && length <= PASSWORD_MAX, text: t('password.rules.length') },
    {
      key: 'login',
      ok: password.length > 0 && (!login || password.toLowerCase() !== login.toLowerCase()),
      text: t('password.rules.notLogin'),
    },
  ]
  return (
    <ul className="flex flex-col gap-1 text-xs" aria-label={t('password.rules.title')}>
      {rules.map((rule) => (
        <li key={rule.key} className={rule.ok ? 'flex items-center gap-1.5 text-success-fg' : 'flex items-center gap-1.5 text-muted-foreground'}>
          {rule.ok ? <Check className="size-3.5" aria-hidden="true" /> : <Circle className="size-3.5" aria-hidden="true" />}
          {rule.text}
        </li>
      ))}
      <li className="flex items-center gap-1.5 text-muted-foreground">
        <Circle className="size-3.5" aria-hidden="true" />
        {t('password.rules.notCommon')}
      </li>
    </ul>
  )
}
