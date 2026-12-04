import { describe, expect, it } from 'vitest'
import { safeNext } from '@/features/auth/safeNext'
import { settingsSchema } from '@/features/settings/settingsSchema'
import { generateTemporaryPassword } from '@/features/staff/staffApi'
import { codePointLength, passwordSchema } from '@/shared/forms/schemas'
import { formatTime } from '@/shared/lib/dates'

describe('safeNext', () => {
  it.each([
    ['/staff', '/staff'],
    ['/staff/2?tab=x', '/staff/2?tab=x'],
    [null, null],
    ['', null],
    ['//evil.example', null],
    ['/\\evil.example', null],
    ['https://evil.example', null],
    ['javascript:alert(1)', null],
    ['/login?next=/x', null],
  ])('%s → %s', (input, expected) => {
    expect(safeNext(input)).toBe(expected)
  })
})

describe('password rules', () => {
  it('counts Unicode code points like the server (emoji is one character)', () => {
    expect(codePointLength('пароль😀')).toBe(7)
    expect(passwordSchema.safeParse('пароль😀').success).toBe(false)
    expect(passwordSchema.safeParse('пароль😀1').success).toBe(true)
    expect(passwordSchema.safeParse('x'.repeat(129)).success).toBe(false)
  })

  it('generates 12-character temporary passwords without ambiguous characters', () => {
    const passwords = new Set(Array.from({ length: 200 }, () => generateTemporaryPassword()))
    expect(passwords.size).toBe(200)
    for (const password of passwords) {
      expect(password).toMatch(/^[a-km-zA-HJ-NP-Z2-9]{12}$/)
    }
  })
})

describe('formatTime', () => {
  it('shows the time in Asia/Bishkek (UTC+6)', () => {
    expect(formatTime('2026-12-02T08:45:00Z')).toBe('14:45')
    expect(formatTime('2026-12-02T18:05:00Z')).toBe('00:05')
  })
})

describe('store settings validation (FR-011)', () => {
  const valid = {
    name: 'Береке',
    address: '',
    phone: '',
    blockOnExpiryDay: false,
    expiryT1Days: 3,
    expiryT2Days: 7,
    expiryT3Days: 14,
    riskWindowDays: 28,
    staffDiscountLimitPct: '10,5',
    returnWindowDays: 14,
    defaultLeadTimeDays: 2,
    defaultOrderCycleDays: 7,
    defaultSafetyDays: 2,
    overdueOrderIgnoreDays: 14,
  }

  it('accepts defaults and normalises a decimal comma', () => {
    const result = settingsSchema.safeParse(valid)
    expect(result.success).toBe(true)
    expect(result.data?.staffDiscountLimitPct).toBe('10.5')
  })

  it('requires thresholds in strict ascending order', () => {
    const result = settingsSchema.safeParse({ ...valid, expiryT2Days: 3 })
    expect(result.success).toBe(false)
    expect(result.error?.issues.map((issue) => issue.path.join('.'))).toContain('expiryT2Days')
  })

  it.each(['50.01', '-1', '10.123', 'abc'])('rejects discount limit %s', (value) => {
    expect(settingsSchema.safeParse({ ...valid, staffDiscountLimitPct: value }).success).toBe(false)
  })

  it('rejects an empty number field', () => {
    expect(settingsSchema.safeParse({ ...valid, returnWindowDays: Number.NaN }).success).toBe(false)
  })
})
