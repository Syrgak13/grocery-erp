import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import audit from '@/locales/ru/audit.json'
import auth from '@/locales/ru/auth.json'
import catalog from '@/locales/ru/catalog.json'
import common from '@/locales/ru/common.json'
import errors from '@/locales/ru/errors.json'
import expenses from '@/locales/ru/expenses.json'
import expiry from '@/locales/ru/expiry.json'
import orders from '@/locales/ru/orders.json'
import replenishment from '@/locales/ru/replenishment.json'
import inventory from '@/locales/ru/inventory.json'
import purchases from '@/locales/ru/purchases.json'
import reports from '@/locales/ru/reports.json'
import returns from '@/locales/ru/returns.json'
import sales from '@/locales/ru/sales.json'
import settings from '@/locales/ru/settings.json'
import staff from '@/locales/ru/staff.json'
import stock from '@/locales/ru/stock.json'
import suppliers from '@/locales/ru/suppliers.json'
import validation from '@/locales/ru/validation.json'

/**
 * Локализация: только русский язык (D-026, ADR-0010, LOCALIZATION_GUIDE §2.1).
 * Детектора языка и переключателя нет. Словари функций пока малы и
 * загружаются сразу; разделение по маршрутам — когда это заметно скажется на размере сборки.
 */
export const resources = {
  ru: { common, errors, validation, auth, staff, settings, catalog, suppliers, purchases, inventory, stock, sales, returns, expenses, reports, expiry, replenishment, orders, audit },
} as const

export const defaultNS = 'common'

void i18n.use(initReactI18next).init({
  lng: 'ru',
  fallbackLng: 'ru',
  supportedLngs: ['ru'],
  ns: ['common', 'errors', 'validation', 'auth', 'staff', 'settings', 'catalog', 'suppliers', 'purchases', 'inventory', 'stock', 'sales', 'returns', 'expenses', 'reports', 'expiry', 'replenishment', 'orders', 'audit'],
  defaultNS,
  resources,
  interpolation: { escapeValue: false },
  returnNull: false,
})

if (typeof document !== 'undefined') {
  document.documentElement.lang = 'ru'
}

export default i18n
