import { describe, expect, it } from 'vitest'
import errors from '@/locales/ru/errors.json'
import { isProblem, problemText } from '@/shared/api/problem'

// Коды ошибок Sprint 0 из backend ErrorCode (D-049) — у каждого должен быть перевод.
const SERVER_CODES = [
  'VALIDATION_FAILED',
  'VALIDATION_REQUIRED',
  'VALIDATION_RANGE',
  'VALIDATION_PATTERN',
  'VALIDATION_FORMAT',
  'VALIDATION_AMOUNT',
  'VALIDATION_QUANTITY_SCALE',
  'UNAUTHENTICATED',
  'ACCESS_DENIED',
  'NOT_FOUND',
  'METHOD_NOT_ALLOWED',
  'UNSUPPORTED_MEDIA_TYPE',
  'INTERNAL_ERROR',
]

describe('problemText', () => {
  it('translates known codes from errors.json, not the server message', () => {
    expect(
      problemText({ status: 403, code: 'ACCESS_DENIED', message: 'server text', requestId: 'r-1' }),
    ).toBe('Нет доступа к этому действию.')
  })

  it('interpolates params', () => {
    expect(problemText({ status: 400, code: 'VALIDATION_QUANTITY_SCALE', params: { scale: 3 } })).toBe(
      'Количество должно быть числом не более чем с 3 знаками после запятой.',
    )
  })

  it('falls back to UNKNOWN with the request id', () => {
    expect(problemText({ status: 409, code: 'SOMETHING_NEW', requestId: 'abc' })).toBe(
      'Что-то пошло не так. Код для поддержки: abc',
    )
  })

  it('has a translation for every server error code', () => {
    for (const code of SERVER_CODES) {
      expect(errors).toHaveProperty(code)
    }
  })
})

describe('isProblem', () => {
  it('recognises problem bodies', () => {
    expect(isProblem({ status: 401, code: 'UNAUTHENTICATED' })).toBe(true)
    expect(isProblem({ status: 401 })).toBe(false)
    expect(isProblem(null)).toBe(false)
  })
})
