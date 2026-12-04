import { describe, expect, it } from 'vitest'
import { formatBusinessDate, formatInstant, todayBusinessDate } from '@/shared/lib/dates'

// Примеры LOCALIZATION_GUIDE §6
describe('formatBusinessDate', () => {
  it('formats YYYY-MM-DD as ДД.ММ.ГГГГ without timezone shift', () => {
    expect(formatBusinessDate('2026-11-26')).toBe('26.11.2026')
    expect(formatBusinessDate('2026-01-01')).toBe('01.01.2026')
  })

  it('rejects anything that is not a business date', () => {
    expect(() => formatBusinessDate('26.11.2026')).toThrow()
  })
})

describe('formatInstant', () => {
  it('shows UTC instants in Asia/Bishkek without a comma', () => {
    expect(formatInstant('2026-11-26T17:30:00Z')).toBe('26.11.2026 23:30')
  })

  it('moves to the next day after 18:00 UTC', () => {
    expect(formatInstant('2026-11-26T18:30:00Z')).toBe('27.11.2026 00:30')
  })
})

describe('todayBusinessDate', () => {
  it('uses Asia/Bishkek: 18:30 UTC is already the next day', () => {
    expect(todayBusinessDate(new Date('2026-11-26T18:30:00Z'))).toBe('2026-11-27')
    expect(todayBusinessDate(new Date('2026-11-26T17:59:00Z'))).toBe('2026-11-26')
  })
})
