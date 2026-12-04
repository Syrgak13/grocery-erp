import { useTranslation } from 'react-i18next'
import type { StaffView } from '@/shared/api/types'
import { Badge } from '@/shared/ui/badge'

export function StaffStatusBadge({ user }: { user: StaffView }) {
  const { t } = useTranslation('staff')
  if (!user.active) {
    return <Badge variant="neutral">{t('status.inactive')}</Badge>
  }
  if (user.mustChangePassword) {
    return <Badge variant="warning">{t('status.mustChangePassword')}</Badge>
  }
  return <Badge variant="success">{t('status.active')}</Badge>
}
