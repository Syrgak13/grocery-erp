import { describe, expect, it } from 'vitest'
import { formatQuantityNumber } from '@/shared/lib/quantity'

// Примеры LOCALIZATION_GUIDE §5
describe('formatQuantityNumber', () => {
  it('shows pieces as whole numbers', () => {
    expect(formatQuantityNumber('3.000', 'PCS')).toBe('3')
  })

  it('shows weight without trailing zeros, up to 3 decimals', () => {
    expect(formatQuantityNumber('1.250', 'KG')).toBe('1,25')
    expect(formatQuantityNumber('0.500', 'L')).toBe('0,5')
    expect(formatQuantityNumber('12.450', 'KG')).toBe('12,45')
    expect(formatQuantityNumber('0.001', 'KG')).toBe('0,001')
  })

  it('uses the minus sign for negative movements', () => {
    expect(formatQuantityNumber('-3', 'PCS')).toBe('−3')
  })
})
