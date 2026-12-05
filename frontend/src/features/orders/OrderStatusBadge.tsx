import { useTranslation } from 'react-i18next'
import type { PurchaseOrderStatus } from '@/shared/api/types'
import { Badge } from '@/shared/ui/badge'

const VARIANT: Record<PurchaseOrderStatus, 'neutral' | 'info' | 'warning' | 'success' | 'danger'> = {
  DRAFT: 'neutral',
  ORDERED: 'info',
  PARTIALLY_RECEIVED: 'warning',
  RECEIVED: 'success',
  CANCELLED: 'neutral',
}

export function OrderStatusBadge({ status }: { status: PurchaseOrderStatus }) {
  const { t } = useTranslation('orders')
  return <Badge variant={VARIANT[status]}>{t(`status.${status}`)}</Badge>
}
