import { describe, expect, it } from 'vitest'
import errors from '@/locales/ru/errors.json'
import { isProblem, problemText } from '@/shared/api/problem'

// Все коды backend ErrorCode (D-049) — у каждого должен быть перевод. Новый код в ErrorCode.java
// добавляется и сюда, и в errors.json.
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
  'AUTH_INVALID_CREDENTIALS',
  'AUTH_LOCKED',
  'AUTH_USER_INACTIVE',
  'AUTH_REFRESH_INVALID',
  'AUTH_REFRESH_REUSED',
  'AUTH_PASSWORD_CHANGE_REQUIRED',
  'CSRF_REJECTED',
  'RATE_LIMITED',
  'VALIDATION_PASSWORD_LENGTH',
  'PASSWORD_TOO_COMMON',
  'PASSWORD_EQUALS_LOGIN',
  'PASSWORD_SAME_AS_CURRENT',
  'PASSWORD_CURRENT_INVALID',
  'USERNAME_TAKEN',
  'INVITE_CODE_INVALID',
  'USER_LIMIT_REACHED',
  'USER_NOT_STAFF',
  'LAST_OWNER',
  'FIELD_NOT_EDITABLE',
  'VALIDATION_THRESHOLD_ORDER',
  'VERSION_CONFLICT',
  'VALIDATION_SORT_FIELD',
  'VALIDATION_PRICE',
  'BARCODE_CHECKSUM',
  'BARCODE_DUPLICATE',
  'BARCODE_LIMIT',
  'UNIT_LOCKED',
  'SHELF_LIFE_WITHOUT_TRACKING',
  'CATEGORY_DEPTH',
  'CATEGORY_NAME_TAKEN',
  'CATEGORY_NOT_EMPTY',
  'CATEGORY_ARCHIVED',
  'PRODUCT_HAS_STOCK',
  'PRODUCT_ARCHIVED',
  'SUPPLIER_ARCHIVED',
  'DOCUMENT_NOT_DRAFT',
  'DOCUMENT_NOT_POSTED',
  'EXPIRY_REQUIRED',
  'EXPIRY_NOT_ALLOWED',
  'EXPIRED_ON_RECEIPT',
  'CONFIRMATION_REQUIRED',
  'BATCH_ALREADY_USED',
  'IDEMPOTENCY_KEY_REQUIRED',
  'IDEMPOTENCY_CONFLICT',
  'REQUEST_IN_PROGRESS',
  'CONCURRENCY_RETRY',
  'STOCK_INSUFFICIENT',
  'BATCH_SET_CHANGED',
  'COUNT_STALE',
  'BATCH_DEPLETED',
  'REASON_REQUIRED',
  'COMMENT_REQUIRED',
  'REASON_EXPIRED_NOT_EXPIRED',
  'COST_REQUIRED',
  'IMPORT_INVALID',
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
    expect(SERVER_CODES.length).toBeGreaterThan(50)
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
