import Big from 'big.js'

/**
 * Предварительная сумма возврата строки (BR-093), как на сервере: round2(итог × кол-во / продано); возврат,
 * закрывающий строку, забирает остаток. Окончательную сумму возвращает сервер.
 */
export function previewRefund(lineTotal: string, returnedAmount: string, sold: string, returned: string, quantity: Big): Big {
  const rest = new Big(lineTotal).minus(returnedAmount)
  const rested = rest.lt(0) ? new Big(0) : rest
  if (new Big(returned).plus(quantity).gte(sold)) return rested.round(2, Big.roundHalfUp)
  const part = new Big(lineTotal).times(quantity).div(sold).round(2, Big.roundHalfUp)
  return part.gt(rested) ? rested : part
}

/** Количество из поля ввода: целое для штучного товара, до 3 знаков для весового; иначе null. */
export function parseReturnQuantity(text: string, unit: 'PCS' | 'KG' | 'L'): Big | null {
  const normalized = text.trim().replace(',', '.')
  const pattern = unit === 'PCS' ? /^\d+$/ : /^\d+(\.\d{1,3})?$/
  if (!pattern.test(normalized)) return null
  const value = new Big(normalized)
  return value.gt(0) ? value : null
}
