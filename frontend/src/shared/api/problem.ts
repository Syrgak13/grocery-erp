import i18n from '@/shared/i18n'

/** Ошибка API в формате RFC 9457 с расширениями проекта (API.md §3, ADR-0009). */
export interface FieldProblem {
  field: string
  code: string
  params?: Record<string, unknown>
}

export interface Problem {
  type?: string
  title?: string
  status: number
  code: string
  message?: string
  params?: Record<string, unknown>
  errors?: FieldProblem[]
  requestId?: string
  timestamp?: string
}

export function isProblem(value: unknown): value is Problem {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as { code?: unknown }).code === 'string' &&
    typeof (value as { status?: unknown }).status === 'number'
  )
}

/**
 * Текст ошибки для пользователя — по коду из errors.json, а не поле message сервера
 * (LOCALIZATION_GUIDE §3.4): тексты интерфейса живут в одном месте.
 */
export function problemText(problem: Problem): string {
  const params = { ...problem.params, requestId: problem.requestId ?? '—' }
  const key = `errors:${problem.code}`
  if (i18n.exists(key)) {
    return i18n.t(key as 'errors:UNKNOWN', params)
  }
  return i18n.t('errors:UNKNOWN', params)
}
