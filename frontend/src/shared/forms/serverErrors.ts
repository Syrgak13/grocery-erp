import type { FieldValues, Path, UseFormSetError } from 'react-hook-form'
import type { Problem } from '@/shared/api/problem'
import { messageWithParams } from './messages'

/**
 * Ошибки полей из ответа сервера (`errors[{field, code}]`, API.md §3) — у соответствующих полей формы.
 * Возвращает true, если хотя бы одна ошибка нашла своё поле; иначе форма показывает общую ошибку.
 */
export function applyServerErrors<T extends FieldValues>(
  problem: Problem,
  setError: UseFormSetError<T>,
  fields: readonly Path<T>[],
): boolean {
  let applied = false
  for (const error of problem.errors ?? []) {
    const field = fields.find((name) => name === error.field)
    if (field) {
      setError(field, { type: 'server', message: messageWithParams(`errors:${error.code}`, error.params) }, { shouldFocus: !applied })
      applied = true
    }
  }
  return applied
}
