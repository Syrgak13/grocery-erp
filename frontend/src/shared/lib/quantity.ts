import Big from 'big.js'

/** Единицы измерения товара (DATABASE.md, catalog). */
export type Unit = 'PCS' | 'KG' | 'L'

const formats: Record<Unit, Intl.NumberFormat> = {
  PCS: new Intl.NumberFormat('ru-KG', { minimumFractionDigits: 0, maximumFractionDigits: 0 }),
  KG: new Intl.NumberFormat('ru-KG', { minimumFractionDigits: 0, maximumFractionDigits: 3 }),
  L: new Intl.NumberFormat('ru-KG', { minimumFractionDigits: 0, maximumFractionDigits: 3 }),
}

/**
 * Число количества без единицы: «1,25», «3». Единицу подставляет вызывающий код
 * через перевод `common:units.<UNIT>` (LOCALIZATION_GUIDE §5).
 */
export function formatQuantityNumber(value: string | Big, unit: Unit): string {
  return formats[unit].format(new Big(value).toString() as `${number}`).replace('-', '−')
}
