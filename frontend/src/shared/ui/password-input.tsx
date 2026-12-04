import { Eye, EyeOff } from 'lucide-react'
import { useState, type ComponentProps, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { cn } from '@/shared/lib/cn'
import { Input } from './input'

/** Поле пароля (P01): кнопка «Показать» и предупреждение о включённом Caps Lock. */
export function PasswordInput({ className, onKeyUp, onKeyDown, ...props }: Omit<ComponentProps<'input'>, 'type'>) {
  const { t } = useTranslation()
  const [visible, setVisible] = useState(false)
  const [capsLock, setCapsLock] = useState(false)

  const trackCapsLock = (event: KeyboardEvent<HTMLInputElement>) => {
    setCapsLock(event.getModifierState?.('CapsLock') ?? false)
  }

  return (
    <div className="flex flex-col gap-1">
      <div className="relative">
        <Input
          type={visible ? 'text' : 'password'}
          className={cn('pr-11', className)}
          onKeyUp={(event) => {
            trackCapsLock(event)
            onKeyUp?.(event)
          }}
          onKeyDown={(event) => {
            trackCapsLock(event)
            onKeyDown?.(event)
          }}
          {...props}
        />
        <button
          type="button"
          onClick={() => setVisible((value) => !value)}
          className="absolute inset-y-0 right-0 flex w-10 items-center justify-center text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring rounded-r-md"
          aria-label={visible ? t('password.hide') : t('password.show')}
          aria-pressed={visible}
        >
          {visible ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
        </button>
      </div>
      {capsLock && <p className="text-xs text-warning-fg">{t('password.capsLock')}</p>}
    </div>
  )
}
