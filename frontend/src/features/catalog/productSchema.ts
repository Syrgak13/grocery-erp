import Big from 'big.js'
import { z } from 'zod'
import { msg } from '@/shared/forms/messages'

const PRICE_PATTERN = /^\d{1,7}([.,]\d{1,2})?$/
const MAX_PRICE = new Big('1000000')

/** «55,5» → «55.50»: сервер принимает деньги строкой с точкой (CLAUDE.md, правило 1). */
export function normalizePrice(value: string): string {
  return new Big(value.trim().replace(',', '.')).toFixed(2)
}

export const priceSchema = z
  .string()
  .trim()
  .refine((value) => PRICE_PATTERN.test(value), { message: 'validation:PRICE' })
  .refine(
    (value) => {
      if (!PRICE_PATTERN.test(value)) return true
      const price = new Big(value.replace(',', '.'))
      return price.gt(0) && price.lte(MAX_PRICE)
    },
    { message: 'validation:PRICE' },
  )

export const barcodeSchema = z
  .string()
  .trim()
  .regex(/^[!-~]{1,32}$/, { message: 'validation:BARCODE_FORMAT' })

export const productSchema = z
  .object({
    name: z.string().trim().min(1, { message: msg.required }).max(200, { message: 'validation:PRODUCT_NAME_LENGTH' }),
    categoryId: z.string(),
    unit: z.enum(['PCS', 'KG', 'L']),
    retailPrice: priceSchema,
    trackExpiry: z.boolean(),
    shelfLifeDays: z
      .string()
      .trim()
      .refine((value) => value === '' || (/^\d{1,4}$/.test(value) && Number(value) >= 1 && Number(value) <= 3650), {
        message: 'validation:SHELF_LIFE',
      }),
    barcodes: z.array(z.object({ value: barcodeSchema })),
  })
export type ProductFormValues = z.infer<typeof productSchema>

export const categoryNameSchema = z
  .string()
  .trim()
  .min(1, { message: msg.required })
  .max(80, { message: 'validation:CATEGORY_NAME_LENGTH' })
