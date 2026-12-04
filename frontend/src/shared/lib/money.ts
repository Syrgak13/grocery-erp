import Big from 'big.js'

/**
 * Деньги на клиенте (CLAUDE.md, правило 1; LOCALIZATION_GUIDE §4).
 * Из API приходят строки ("1234.56"); считаем только через big.js, никогда не через number.
 */
Big.RM = Big.roundHalfUp
Big.DP = 4

const MINUS = '−'

const moneyFormat = new Intl.NumberFormat('ru-KG', {
  style: 'currency',
  currency: 'KGS',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

const amountFormat = new Intl.NumberFormat('ru-KG', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

export type MoneyValue = string | Big

/** Округление денег до 2 знаков HALF_UP, как на сервере. */
export function toMoney(value: MoneyValue): Big {
  return new Big(value).round(2, Big.roundHalfUp)
}

/**
 * «1 234,56 сом». Intl.NumberFormat форматирует строку как точное десятичное число,
 * поэтому сумма не проходит через double.
 */
export function formatMoney(value: MoneyValue): string {
  return moneyFormat.format(toMoney(value).toFixed(2) as `${number}`).replace('-', MINUS)
}

/** Только число без «сом» — для колонок с заголовком «Сумма, сом». */
export function formatAmount(value: MoneyValue): string {
  return amountFormat.format(toMoney(value).toFixed(2) as `${number}`).replace('-', MINUS)
}

/** Сумма денежных строк. */
export function sumMoney(values: readonly MoneyValue[]): Big {
  return values.reduce<Big>((total, value) => total.plus(value), new Big(0))
}

/** Процент из строки API («42.86») → «42,86 %». */
export function formatPercent(value: MoneyValue): string {
  return `${formatAmount(value)} %`
}
