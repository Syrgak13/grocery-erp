import Big from 'big.js'
import { useTranslation } from 'react-i18next'
import type { SaleView } from '@/shared/api/types'
import { formatInstant } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'

/**
 * Нефискальный чек (FR-098, AC-POS-10): магазин, номер, дата и время по Бишкеку, строки, итог и надпись
 * «Не является фискальным чеком» вверху и внизу. При печати виден только он (`#print-receipt`, styles.css).
 */
export function Receipt({ sale, storeName, storeAddress }: { sale: SaleView; storeName: string; storeAddress: string | null }) {
  const { t } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const discount = new Big(sale.discountAmount).gt(0)
  return (
    <div id="print-receipt" className="mx-auto w-full max-w-xs rounded-md border bg-card p-4 font-mono text-xs leading-relaxed">
      <p className="text-center font-bold uppercase">{t('receipt.nonFiscal')}</p>
      <p className="mt-2 text-center text-sm font-semibold">{storeName}</p>
      {storeAddress && <p className="text-center">{storeAddress}</p>}
      <p className="mt-2">{t('receipt.number', { number: sale.number })}</p>
      <p>{formatInstant(sale.postedAt)}</p>
      {sale.cashier.fullName && <p>{t('receipt.cashier', { name: sale.cashier.fullName })}</p>}
      <hr className="my-2 border-dashed" />
      <ul className="flex flex-col gap-1">
        {sale.lines.map((line) => {
          const lineDiscount = new Big(line.lineDiscountAmount).plus(line.receiptDiscountAmount)
          return (
            <li key={line.lineNo}>
              <p>{line.productName}</p>
              <p className="flex justify-between gap-2">
                <span>
                  {t('receipt.line', {
                    qty: `${formatQuantityNumber(line.quantity, line.unit)} ${tc(`units.${line.unit}`)}`,
                    price: formatAmount(line.basePrice),
                  })}
                </span>
                <span>{formatAmount(line.totalAmount)}</span>
              </p>
              {new Big(line.markdownAmount).gt(0) && (
                <p className="flex justify-between gap-2 text-muted-foreground">
                  <span>{t('receipt.markdown')}</span>
                  <span>−{formatAmount(line.markdownAmount)}</span>
                </p>
              )}
              {lineDiscount.gt(0) && (
                <p className="flex justify-between gap-2 text-muted-foreground">
                  <span>{t('receipt.discount')}</span>
                  <span>−{formatAmount(lineDiscount)}</span>
                </p>
              )}
            </li>
          )
        })}
      </ul>
      <hr className="my-2 border-dashed" />
      {discount && (
        <p className="flex justify-between">
          <span>{t('receipt.discount')}</span>
          <span>−{formatAmount(sale.discountAmount)}</span>
        </p>
      )}
      <p className="flex justify-between text-sm font-bold">
        <span>{t('receipt.total')}</span>
        <span>{formatMoney(sale.totalAmount)}</span>
      </p>
      <p className="flex justify-between">
        <span>{t('receipt.payment')}</span>
        <span>{t(`payment.methods.${sale.paymentMethod}`)}</span>
      </p>
      {sale.cashReceived && (
        <>
          <p className="flex justify-between">
            <span>{t('receipt.received')}</span>
            <span>{formatAmount(sale.cashReceived)}</span>
          </p>
          <p className="flex justify-between">
            <span>{t('receipt.change')}</span>
            <span>{formatAmount(sale.changeAmount ?? '0')}</span>
          </p>
        </>
      )}
      <p className="mt-2 text-center font-bold uppercase">{t('receipt.nonFiscal')}</p>
    </div>
  )
}
