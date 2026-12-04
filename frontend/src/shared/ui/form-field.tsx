import { useId, type ReactElement, type ReactNode } from 'react'
import { cloneElement } from 'react'
import { translateMessage } from '@/shared/forms/messages'
import { Label } from './label'

interface FormFieldProps {
  label: string
  /** Сообщение об ошибке — ключ перевода (`validation:…`, `errors:…`) или готовый текст. */
  error?: string | undefined
  hint?: ReactNode
  optional?: string | undefined
  children: ReactElement<{ id?: string; 'aria-invalid'?: boolean | undefined; 'aria-describedby'?: string | undefined }>
}

/**
 * Подпись, поле, подсказка и ошибка у поля (UI_UX §6): ошибка связана с полем через
 * aria-describedby и читается программой чтения с экрана.
 */
export function FormField({ label, error, hint, optional, children }: FormFieldProps) {
  const id = useId()
  const hintId = `${id}-hint`
  const errorId = `${id}-error`
  const describedBy = [hint ? hintId : null, error ? errorId : null].filter(Boolean).join(' ') || undefined
  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={id}>
        {label}
        {optional && <span className="ml-1 font-normal text-muted-foreground">{optional}</span>}
      </Label>
      {cloneElement(children, { id, 'aria-invalid': error ? true : undefined, 'aria-describedby': describedBy })}
      {hint && !error && (
        <p id={hintId} className="text-xs text-muted-foreground">
          {hint}
        </p>
      )}
      {error && (
        <p id={errorId} className="text-xs text-destructive">
          {translateMessage(error)}
        </p>
      )}
    </div>
  )
}
