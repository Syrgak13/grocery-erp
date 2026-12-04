import i18n from '@/shared/i18n'

/**
 * Сообщения форм хранятся как ключи перевода (`validation:VALIDATION_REQUIRED`), чтобы схемы Zod
 * не содержали текста интерфейса. Незнакомый ключ показывается как общая ошибка формата.
 */
export function translateMessage(message: string): string {
  const separator = message.indexOf(PARAMS_SEPARATOR)
  const key = separator < 0 ? message : message.slice(0, separator)
  let params: Record<string, unknown> = {}
  if (separator >= 0) {
    try {
      params = JSON.parse(message.slice(separator + PARAMS_SEPARATOR.length - 1)) as Record<string, unknown>
    } catch {
      params = {}
    }
  }
  if (i18n.exists(key)) {
    return i18n.t(key as 'validation:VALIDATION_FORMAT', params)
  }
  return i18n.t('validation:VALIDATION_FORMAT')
}

const PARAMS_SEPARATOR = '?{'

/**
 * Ключ сообщения с параметрами подстановки (`errors:BARCODE_DUPLICATE?{"productName":"Кефир"}`):
 * react-hook-form хранит у ошибки только строку, а тексту нужны параметры с сервера.
 */
export function messageWithParams(key: string, params: Record<string, unknown> | undefined): string {
  return params && Object.keys(params).length > 0 ? `${key}?${JSON.stringify(params)}` : key
}

export const msg = {
  required: 'validation:VALIDATION_REQUIRED',
  format: 'validation:VALIDATION_FORMAT',
  range: 'validation:VALIDATION_RANGE',
  login: 'validation:LOGIN_FORMAT',
  passwordLength: 'validation:PASSWORD_LENGTH',
  passwordEqualsLogin: 'validation:PASSWORD_EQUALS_LOGIN',
  passwordMismatch: 'validation:PASSWORD_MISMATCH',
  fullNameLength: 'validation:FULL_NAME_LENGTH',
  storeNameLength: 'validation:STORE_NAME_LENGTH',
  acceptTerms: 'validation:ACCEPT_TERMS',
  thresholdOrder: 'validation:THRESHOLD_ORDER',
  percent: 'validation:PERCENT',
} as const
