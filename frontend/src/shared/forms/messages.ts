import i18n from '@/shared/i18n'

/**
 * Сообщения форм хранятся как ключи перевода (`validation:VALIDATION_REQUIRED`), чтобы схемы Zod
 * не содержали текста интерфейса. Незнакомый ключ показывается как общая ошибка формата.
 */
export function translateMessage(message: string): string {
  if (i18n.exists(message)) {
    return i18n.t(message as 'validation:VALIDATION_FORMAT')
  }
  return i18n.t('validation:VALIDATION_FORMAT')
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
