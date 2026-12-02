import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import common from '@/locales/ru/common.json'
import errors from '@/locales/ru/errors.json'
import validation from '@/locales/ru/validation.json'

/**
 * Локализация: только русский язык (D-026, ADR-0010, LOCALIZATION_GUIDE §2.1).
 * Детектора языка и переключателя нет. Пространства имён функций будут подгружаться вместе с маршрутами.
 */
export const resources = {
  ru: { common, errors, validation },
} as const

export const defaultNS = 'common'

void i18n.use(initReactI18next).init({
  lng: 'ru',
  fallbackLng: 'ru',
  supportedLngs: ['ru'],
  ns: ['common', 'errors', 'validation'],
  defaultNS,
  resources,
  interpolation: { escapeValue: false },
  returnNull: false,
})

if (typeof document !== 'undefined') {
  document.documentElement.lang = 'ru'
}

export default i18n
