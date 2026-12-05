import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { isOwnerRiskBatch, type RiskBatch, type RiskLevel } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { useQty } from './riskFormat'

const LEVEL_VARIANT: Record<RiskLevel, 'danger' | 'warning' | 'info' | 'neutral'> = {
  EXPIRED: 'danger',
  CRITICAL: 'danger',
  HIGH: 'warning',
  MEDIUM: 'info',
  LOW: 'neutral',
}

export function LevelBadge({ level }: { level: RiskLevel }) {
  const { t } = useTranslation('expiry')
  return <Badge variant={LEVEL_VARIANT[level]}>{t(`levels.${level}`)}</Badge>
}

/** Пометки партии: заблокирована, уценена, мало данных. */
export function BatchFlags({ batch }: { batch: RiskBatch }) {
  const { t } = useTranslation('expiry')
  return (
    <>
      {batch.blocked && <Badge variant="danger">{t('blocked')}</Badge>}
      {batch.markedDown && <Badge variant="info">{t('markedDown')}</Badge>}
      {batch.lowData && <Badge variant="warning">{t('lowData')}</Badge>}
    </>
  )
}

/**
 * Объяснение расчёта числами (FR-185, AC-RISK-05). Параметры приходят с сервера; деньги — только
 * в ответе OWNER (у STAFF их в DTO нет, правило 7).
 */
export function ExplanationText({ batch }: { batch: RiskBatch }) {
  const { t } = useTranslation('expiry')
  const qty = useQty()
  const unit = batch.product.unit
  const p = batch.explanation.params
  const params = {
    ...p,
    expiryDate: formatBusinessDate(batch.expiryDate),
    qtyOnHand: qty(p.qtyOnHand ?? batch.qtyOnHand, unit),
    expectedSold: qty(p.expectedSold ?? batch.expectedSold, unit),
    riskQty: qty(p.riskQty ?? batch.riskQty, unit),
    netSold: qty(p.netSold ?? '0', unit),
  }
  return (
    <div className="flex flex-col gap-1 text-sm">
      <p>{t(`explanation.${batch.explanation.code}`, params)}</p>
      {isOwnerRiskBatch(batch) && batch.explanation.code !== 'NO_RISK' && (
        <p>{t('explanation.value', { valueAtCost: formatMoney(batch.valueAtCost), avgCost: formatMoney(batch.avgCost) })}</p>
      )}
      {batch.lowData && batch.explanation.code !== 'EXPIRED' && <p className="text-muted-foreground">{t('explanation.lowData')}</p>}
    </div>
  )
}

/** Кнопка «Объяснение» с раскрывающимся текстом. */
export function ExplanationToggle({ batch }: { batch: RiskBatch }) {
  const { t } = useTranslation('expiry')
  const [open, setOpen] = useState(false)
  return (
    <div className="flex flex-col items-start gap-1">
      <Button variant="link" size="sm" className="h-auto px-0" aria-expanded={open} onClick={() => setOpen(!open)}>
        {open ? t('hideExplanation') : t('showExplanation')}
      </Button>
      {open && <ExplanationText batch={batch} />}
    </div>
  )
}
