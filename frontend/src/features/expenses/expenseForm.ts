import Big from 'big.js'
import { z } from 'zod'
import { msg } from '@/shared/forms/messages'

export const selectClass = 'h-10 rounded-md border border-input bg-card px-3 text-sm'

const MAX_AMOUNT = new Big('10000000')

/** AC-EXPN-01: > 0 и ≤ 10 000 000,00, не больше 2 знаков; сервер проверяет снова. */
export const amountSchema = z
  .string()
  .trim()
  .min(1, { message: msg.required })
  .refine(
    (value) => {
      const text = value.replace(/\s/g, '').replace(',', '.')
      if (!/^\d{1,8}(\.\d{1,2})?$/.test(text)) return false
      const amount = new Big(text)
      return amount.gt(0) && amount.lte(MAX_AMOUNT)
    },
    { message: 'errors:VALIDATION_AMOUNT' },
  )
