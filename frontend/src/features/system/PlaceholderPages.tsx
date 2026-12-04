import { useTranslation } from 'react-i18next'
import { PageHeader } from '@/shared/ui/page-header'

/** Честная заглушка кассы до Sprint 5: никаких выдуманных цифр (D-044). */
export function PosPlaceholder() {
  const { t } = useTranslation()
  return <PageHeader title={t('placeholder.posTitle')} description={t('placeholder.posDescription')} />
}
