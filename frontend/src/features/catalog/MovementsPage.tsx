import { useTranslation } from 'react-i18next'
import { PageHeader } from '@/shared/ui/page-header'
import { MovementsTable } from './MovementsTable'

/** P10. Журнал движений (FR-071): только чтение, записи неизменяемы (BR-111). */
export function MovementsPage() {
  const { t } = useTranslation('inventory')
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('movements.title')} description={t('movements.description')} />
      <MovementsTable />
    </div>
  )
}
