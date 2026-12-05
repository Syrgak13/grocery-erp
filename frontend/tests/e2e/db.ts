import { execFileSync } from 'node:child_process'

/**
 * Рекомендации пополнения считаются по продажам прошлых дней (сегодняшние в окно не входят, D-062), а
 * у e2e нет прошлых дней. Поэтому после настоящей продажи через кассу тест сдвигает её на 3 дня назад, а
 * первую приёмку — на 30 дней, прямо в базе стека: `docker exec <контейнер db> psql` от суперпользователя
 * через локальный сокет. Включается переменной E2E_DB_EXEC=1 (CI и локальный прогон).
 */
export const canBackdate = process.env.E2E_DB_EXEC === '1'

export function backdateSales(login: string): void {
  if (!/^[a-z0-9.-]+$/.test(login)) throw new Error(`unexpected login ${login}`)
  const store = `(SELECT store_id FROM app_user WHERE login = '${login}')`
  const sql = [
    `UPDATE sale SET business_date = business_date - 3 WHERE store_id = ${store}`,
    `UPDATE sale_item SET business_date = business_date - 3 WHERE store_id = ${store}`,
    `UPDATE product_stock SET first_receipt_date = first_receipt_date - 30 WHERE store_id = ${store}`,
  ].join('; ')
  const container = process.env.E2E_DB_CONTAINER ?? 'grocery-erp-db-1'
  execFileSync('docker', ['exec', container, 'psql', '-U', 'postgres', '-d', 'grocery', '-v', 'ON_ERROR_STOP=1', '-c', sql], { stdio: 'pipe' })
}
