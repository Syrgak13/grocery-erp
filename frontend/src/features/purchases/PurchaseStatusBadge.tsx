import { useTranslation } from 'react-i18next'
import type { PurchaseStatus } from '@/shared/api/types'
import { Badge } from '@/shared/ui/badge'

const VARIANT = { DRAFT: 'warning', POSTED: 'success', CANCELLED: 'neutral' } as const

export function PurchaseStatusBadge({ status }: { status: PurchaseStatus }) {
  const { t } = useTranslation('purchases')
  return <Badge variant={VARIANT[status]}>{t(`status.${status}`)}</Badge>
}
