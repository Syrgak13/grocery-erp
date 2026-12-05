import Big from 'big.js'

const numberFormat = new Intl.NumberFormat('ru-KG', { maximumFractionDigits: 3 })

/** Число из объяснения: строка с точкой → «1,25» (CLAUDE.md, правило 1: без float в расчётах, только вывод). */
export function explanationNumber(value: string): string {
  return numberFormat.format(new Big(value).toString() as `${number}`).replace('-', '−')
}
