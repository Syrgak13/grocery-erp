import Big from 'big.js'
import { describe, expect, it } from 'vitest'
import { formatAmount, formatMoney, sumMoney, toMoney } from '@/shared/lib/money'

const NBSP = '\u00a0'

// Примеры LOCALIZATION_GUIDE §4
describe('formatMoney', () => {
  it('formats with non-breaking spaces, comma and «сом»', () => {
    expect(formatMoney('1234.56')).toBe(`1${NBSP}234,56${NBSP}сом`)
  })

  it('always shows two decimals, including zero', () => {
    expect(formatMoney('55')).toBe(`55,00${NBSP}сом`)
    expect(formatMoney('0')).toBe(`0,00${NBSP}сом`)
  })

  it('uses the minus sign U+2212 for negatives', () => {
    expect(formatMoney('-1234.56')).toBe(`−1${NBSP}234,56${NBSP}сом`)
  })

  it('does not lose precision on large amounts (no double)', () => {
    expect(formatMoney('999999999999.99')).toBe(`999${NBSP}999${NBSP}999${NBSP}999,99${NBSP}сом`)
  })

  it('formats an amount without the currency for «Сумма, сом» columns', () => {
    expect(formatAmount('1234.5')).toBe(`1${NBSP}234,50`)
  })
})

describe('money arithmetic', () => {
  it('rounds HALF_UP to 2 decimals like the server', () => {
    expect(toMoney('10.005').toFixed(2)).toBe('10.01')
    expect(toMoney('10.004').toFixed(2)).toBe('10.00')
  })

  it('sums decimal strings exactly (0.1 + 0.2 = 0.30)', () => {
    expect(sumMoney(['0.10', '0.20']).toFixed(2)).toBe('0.30')
    expect(sumMoney([new Big('33.33'), '33.33', '33.34']).toFixed(2)).toBe('100.00')
  })
})
