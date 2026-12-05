import { useTranslation } from 'react-i18next'
import type { RiskLevel } from '@/shared/api/types'
import { formatQuantityNumber, type Unit } from '@/shared/lib/quantity'

export const RISK_LEVELS: RiskLevel[] = ['EXPIRED', 'CRITICAL', 'HIGH', 'MEDIUM', 'LOW']

/** Количество с единицей: «3 шт», «1,25 кг». */
export function useQty() {
  const { t } = useTranslation()
  return (value: string, unit: Unit) => `${formatQuantityNumber(value, unit)} ${t(`units.${unit}`)}`
}
