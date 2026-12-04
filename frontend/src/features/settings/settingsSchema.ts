import { z } from 'zod'
import { msg } from '@/shared/forms/messages'

const intIn = (min: number, max: number) => z.number({ error: msg.required }).int(msg.range).min(min, msg.range).max(max, msg.range)

/** Те же диапазоны, что CHECK-ограничения V002 и проверка на сервере (FR-011, BR-020, BR-081, BR-092). */
export const settingsSchema = z
  .object({
    name: z.string().trim().min(1, msg.required).max(120, msg.storeNameLength),
    address: z.string().trim().max(300, msg.range),
    phone: z.string().trim().max(30, msg.range),
    blockOnExpiryDay: z.boolean(),
    expiryT1Days: intIn(1, 60),
    expiryT2Days: intIn(1, 60),
    expiryT3Days: intIn(1, 60),
    riskWindowDays: intIn(7, 90),
    staffDiscountLimitPct: z
      .string()
      .trim()
      .transform((value) => value.replace(',', '.'))
      .pipe(z.string().regex(/^\d{1,2}(\.\d{1,2})?$/, msg.percent).refine((value) => Number(value) <= 50, msg.percent)),
    returnWindowDays: intIn(0, 30),
    defaultLeadTimeDays: intIn(0, 60),
    defaultOrderCycleDays: intIn(1, 30),
    defaultSafetyDays: intIn(0, 30),
    overdueOrderIgnoreDays: intIn(1, 60),
  })
  .refine((v) => v.expiryT2Days > v.expiryT1Days, { path: ['expiryT2Days'], message: msg.thresholdOrder })
  .refine((v) => v.expiryT3Days > v.expiryT2Days, { path: ['expiryT3Days'], message: msg.thresholdOrder })

export type FormInput = z.input<typeof settingsSchema>
export type FormOutput = z.output<typeof settingsSchema>

export const NUMBER_FIELDS = [
  'expiryT1Days',
  'expiryT2Days',
  'expiryT3Days',
  'riskWindowDays',
  'returnWindowDays',
  'defaultLeadTimeDays',
  'defaultOrderCycleDays',
  'defaultSafetyDays',
  'overdueOrderIgnoreDays',
] as const
export const SERVER_FIELDS = ['name', 'address', 'phone', 'staffDiscountLimitPct', ...NUMBER_FIELDS] as const
