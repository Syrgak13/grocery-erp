import Big from 'big.js'
import { useTranslation } from 'react-i18next'
import type { ReplenishmentExplanation as Explanation } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { explanationNumber } from './explanationNumber'


/**
 * Объяснение рекомендации пополнения числами (FR-192, FR-208, BR-177). Числа считает сервер;
 * здесь только шаблон. Используется в разделе «Пополнение» и в строке заказа (снимок, FR-194).
 */
export function ReplenishmentExplanationText({ explanation }: { explanation: Explanation }) {
  const { t } = useTranslation('replenishment')
  const p = explanation.params
  const n = explanationNumber
  if (new Big(p.D).eq(0)) {
    return <p className="text-sm text-muted-foreground">{t('explanation.zeroDemand', { periodDays: p.periodDays })}</p>
  }
  return (
    <div className="flex flex-col gap-1 text-sm">
      <p>{t('explanation.demand', { D: n(p.D), periodDays: p.periodDays })}</p>
      <p>{t('explanation.lead', { L: p.L, R: p.R, safetyDays: p.safetyDays, SS: n(p.SS) })}</p>
      <p>{t('explanation.target', { ROP: n(p.ROP), T: n(p.T) })}</p>
      <p>{t('explanation.available', { stock: n(p.stock), expiring: n(p.expiringBeforeDelivery), A: n(p.A) })}</p>
      <p>{t('explanation.expected', { E: n(p.E) })}</p>
      {p.expected.length > 0 && (
        <ul className="list-disc pl-5 text-muted-foreground">
          {p.expected.map((line) => (
            <li key={line.orderId}>
              {t('explanation.expectedLine', { number: line.orderNumber, date: formatBusinessDate(line.expectedDate), qty: n(line.quantity) })}
            </li>
          ))}
        </ul>
      )}
      <p>{t('explanation.need', { T: n(p.T), A: n(p.A), E: n(p.E), need: n(p.need) })}</p>
      {p.recommended ? (
        <p className="font-medium">
          {t('explanation.rounding', { multiple: n(p.multiple), minOrder: n(p.minOrder), result: n(p.result) })}
        </p>
      ) : (
        <p className="font-medium">{t('explanation.notNeeded')}</p>
      )}
      {p.cap !== null && <p>{t('explanation.cap', { cap: n(p.cap) })}</p>}
      {p.flags.map((flag) => (
        <p key={flag} className="text-warning-fg">
          {t(`explanation.flag.${flag}`)}
        </p>
      ))}
    </div>
  )
}
