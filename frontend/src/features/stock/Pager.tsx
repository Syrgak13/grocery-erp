import { useTranslation } from 'react-i18next'
import { Button } from '@/shared/ui/button'

/** Постраничная навигация списков склада. */
export function Pager({ page, pages, onPage }: { page: number; pages: number; onPage: (page: number) => void }) {
  const { t } = useTranslation('stock')
  if (pages <= 1) {
    return null
  }
  const label = t('writeOffs.pageOf', { page: page + 1, pages })
  return (
    <nav className="flex items-center justify-between gap-2" aria-label={label}>
      <Button variant="outline" disabled={page === 0} onClick={() => onPage(page - 1)}>
        {t('writeOffs.prev')}
      </Button>
      <span className="text-sm text-muted-foreground">{label}</span>
      <Button variant="outline" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>
        {t('writeOffs.next')}
      </Button>
    </nav>
  )
}
