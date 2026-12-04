import { useTranslation } from 'react-i18next'
import type { ReturnView } from '@/shared/api/types'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'

/**
 * Квитанция возврата по образцу чека (FR-098): магазин, номер возврата, исходный чек, строки, сумма к выдаче и
 * «Не является фискальным документом» вверху и внизу. При печати виден только он (`#print-receipt`, styles.css).
 */
export function ReturnReceipt({ doc, storeName }: { doc: ReturnView; storeName: string }) {
  const { t } = useTranslation('returns')
  const { t: ts } = useTranslation('sales')
  const { t: tc } = useTranslation()
  return (
    <div id="print-receipt" className="mx-auto w-full max-w-xs rounded-md border bg-card p-4 font-mono text-xs leading-relaxed">
      <p className="text-center font-bold uppercase">{t('receipt.nonFiscal')}</p>
      <p className="mt-2 text-center text-sm font-semibold">{storeName}</p>
      <p className="mt-2">{t('receipt.title', { number: doc.number })}</p>
      <p>{t('receipt.sale', { number: doc.saleNumber, date: formatBusinessDate(doc.saleDate) })}</p>
      <p>{formatInstant(doc.postedAt)}</p>
      {doc.postedBy.fullName && <p>{t('receipt.postedBy', { name: doc.postedBy.fullName })}</p>}
      <hr className="my-2 border-dashed" />
      <ul className="flex flex-col gap-1">
        {doc.lines.map((line) => (
          <li key={line.lineNo}>
            <p>{line.productName}</p>
            <p className="flex justify-between gap-2">
              <span>
                {t('receipt.line', { qty: `${formatQuantityNumber(line.quantity, line.unit)} ${tc(`units.${line.unit}`)}` })}
                {(line.condition === 'DAMAGED' || line.forcedDamaged) && ` · ${t('receipt.damaged')}`}
              </span>
              <span>{formatAmount(line.refundAmount)}</span>
            </p>
          </li>
        ))}
      </ul>
      <hr className="my-2 border-dashed" />
      <p className="flex justify-between text-sm font-bold">
        <span>{t('receipt.total')}</span>
        <span>{formatMoney(doc.refundAmount)}</span>
      </p>
      <p className="flex justify-between">
        <span>{t('receipt.method')}</span>
        <span>{ts(`payment.methods.${doc.refundMethod}`)}</span>
      </p>
      <p className="mt-2 text-center font-bold uppercase">{t('receipt.nonFiscal')}</p>
    </div>
  )
}
