import Big from 'big.js'
import { z } from 'zod'
import type { PurchaseLineView, PurchaseRequest, PurchaseView, ReceiptTemplate } from '@/shared/api/types'
import { msg } from '@/shared/forms/messages'

const DECIMAL = /^\d{1,7}([.,]\d+)?$/
const MAX_COST = new Big('1000000')
const MAX_QUANTITY = new Big('999999')

function decimal(value: string): Big | null {
  const text = value.trim()
  return DECIMAL.test(text) ? new Big(text.replace(',', '.')) : null
}

function scaleOf(value: string): number {
  const text = value.trim().replace(',', '.')
  const dot = text.indexOf('.')
  return dot < 0 ? 0 : text.slice(dot + 1).replace(/0+$/, '').length
}

const lineSchema = z
  .object({
    productId: z.number(),
    productName: z.string(),
    unit: z.enum(['PCS', 'KG', 'L']),
    trackExpiry: z.boolean(),
    quantity: z.string(),
    unitCost: z.string(),
    expiryDate: z.string(),
    productionDate: z.string(),
  })
  .superRefine((line, ctx) => {
    const quantity = decimal(line.quantity)
    if (!quantity || quantity.lte(0) || quantity.gt(MAX_QUANTITY)) {
      ctx.addIssue({ code: 'custom', path: ['quantity'], message: 'purchases:validation.QUANTITY' })
    } else if (line.unit === 'PCS' && scaleOf(line.quantity) > 0) {
      ctx.addIssue({ code: 'custom', path: ['quantity'], message: 'purchases:validation.QUANTITY_PCS' })
    } else if (scaleOf(line.quantity) > 3) {
      ctx.addIssue({ code: 'custom', path: ['quantity'], message: 'purchases:validation.QUANTITY_SCALE' })
    }
    const cost = decimal(line.unitCost)
    if (!cost || cost.gt(MAX_COST) || scaleOf(line.unitCost) > 4) {
      ctx.addIssue({ code: 'custom', path: ['unitCost'], message: 'purchases:validation.UNIT_COST' })
    }
    if (line.trackExpiry && !line.expiryDate) {
      ctx.addIssue({ code: 'custom', path: ['expiryDate'], message: 'purchases:validation.EXPIRY_REQUIRED' })
    }
    // Даты YYYY-MM-DD сравниваются как строки
    if (line.productionDate && line.expiryDate && line.productionDate > line.expiryDate) {
      ctx.addIssue({ code: 'custom', path: ['productionDate'], message: 'purchases:validation.PRODUCTION_AFTER_EXPIRY' })
    }
  })

export const purchaseSchema = z.object({
  supplierId: z.string(),
  invoiceNumber: z.string().trim().max(50, { message: msg.range }),
  invoiceDate: z.string(),
  lines: z.array(lineSchema),
})

export type PurchaseFormValues = z.infer<typeof purchaseSchema>
export type PurchaseFormLine = PurchaseFormValues['lines'][number]

/** Строка черновика с сервера: срок сохранён только у товаров с учётом сроков (сервер это проверяет). */
function fromLine(line: PurchaseLineView): PurchaseFormLine {
  return {
    productId: line.productId,
    productName: line.productName,
    unit: line.unit,
    trackExpiry: line.expiryDate !== null,
    quantity: new Big(line.quantity).toString(),
    unitCost: new Big(line.unitCost).toString(),
    expiryDate: line.expiryDate ?? '',
    productionDate: line.productionDate ?? '',
  }
}

export function toFormValues(purchase: PurchaseView | null): PurchaseFormValues {
  return {
    supplierId: purchase?.supplier ? String(purchase.supplier.id) : '',
    invoiceNumber: purchase?.invoiceNumber ?? '',
    invoiceDate: purchase?.invoiceDate ?? '',
    lines: (purchase?.lines ?? []).map(fromLine),
  }
}

/** Новая приёмка по заказу: количество — ожидаемый остаток, цена — последняя цена пары (FR-058). */
export function fromTemplate(template: ReceiptTemplate): PurchaseFormValues {
  return {
    supplierId: String(template.supplier.id),
    invoiceNumber: '',
    invoiceDate: '',
    lines: template.lines.map((line) => ({
      productId: line.productId,
      productName: line.productName,
      unit: line.unit,
      trackExpiry: line.trackExpiry,
      quantity: new Big(line.quantity).toString(),
      unitCost: line.unitCost ? new Big(line.unitCost).toString() : '',
      expiryDate: '',
      productionDate: '',
    })),
  }
}

/** Числа уходят строками с точкой (CLAUDE.md, правило 1). */
export function toRequest(values: PurchaseFormValues): PurchaseRequest {
  return {
    ...(values.supplierId ? { supplierId: Number(values.supplierId) } : {}),
    ...(values.invoiceNumber.trim() ? { invoiceNumber: values.invoiceNumber.trim() } : {}),
    ...(values.invoiceDate ? { invoiceDate: values.invoiceDate } : {}),
    lines: values.lines.map((line) => ({
      productId: line.productId,
      quantity: line.quantity.trim().replace(',', '.'),
      unitCost: line.unitCost.trim().replace(',', '.'),
      ...(line.expiryDate ? { expiryDate: line.expiryDate } : {}),
      ...(line.productionDate ? { productionDate: line.productionDate } : {}),
    })),
  }
}

/** Сумма строки как на сервере: round2(количество × цена), HALF_UP. Некорректный ввод — null. */
export function lineAmount(line: Pick<PurchaseFormLine, 'quantity' | 'unitCost'>): Big | null {
  const quantity = decimal(line.quantity)
  const cost = decimal(line.unitCost)
  return quantity && cost ? quantity.times(cost).round(2, Big.roundHalfUp) : null
}

/** Поле ошибки сервера `lines[0].quantity` → путь формы `lines.0.quantity`. */
export function formPath(field: string): string {
  return field.replace(/\[(\d+)\]/g, '.$1')
}
