import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { BulkExpiredDialog } from './BulkExpiredDialog'
import { Pager } from './Pager'
import { readPage } from './readPage'
import { writeOffsQuery } from './stockApi'

/** Списания (FR-121–FR-127): стоимость видит только OWNER, массовое списание истёкших — тоже. */
export function WriteOffListPage() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const [params, setParams] = useSearchParams()
  const page = readPage(params.get('page'))
  const list = useQuery(writeOffsQuery(page))
  const data = list.data

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('writeOffs.title')}
        description={t('writeOffs.description')}
        actions={
          <div className="flex flex-wrap gap-2">
            {isOwner && <BulkExpiredDialog />}
            <Button asChild>
              <Link to="/write-offs/new">
                <Plus aria-hidden="true" />
                {t('writeOffs.add')}
              </Link>
            </Button>
          </div>
        }
      />
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('writeOffs.loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {data && data.items.length === 0 && <Alert variant="info">{t('writeOffs.empty')}</Alert>}
      {data && data.items.length > 0 && (
        <>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('writeOffs.columns.number')}</TableHead>
                  <TableHead>{t('writeOffs.columns.date')}</TableHead>
                  <TableHead>{t('writeOffs.columns.kind')}</TableHead>
                  <TableHead className="text-right">{t('writeOffs.columns.lines')}</TableHead>
                  {isOwner && <TableHead className="text-right">{t('writeOffs.columns.total')}</TableHead>}
                  <TableHead>{t('writeOffs.columns.status')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((item) => (
                  <TableRow key={item.id}>
                    <TableCell>
                      <Link className="font-medium text-primary underline-offset-4 hover:underline" to={`/write-offs/${item.id}`}>
                        {t('writeOffs.number', { number: item.number })}
                      </Link>
                    </TableCell>
                    <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(item.postedAt)}</TableCell>
                    <TableCell>{t(`writeOffs.kind.${item.kind}`)}</TableCell>
                    <TableCell className="text-right tabular-nums">{item.lineCount}</TableCell>
                    {isOwner && <TableCell className="text-right tabular-nums">{item.totalCost ? formatMoney(item.totalCost) : tc('dash')}</TableCell>}
                    <TableCell>
                      <Badge variant={item.status === 'REVERSED' ? 'warning' : 'success'}>{t(`writeOffs.status.${item.status}`)}</Badge>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          <Pager page={data.page} pages={data.totalPages} onPage={(next) => setParams(next ? { page: String(next) } : {}, { replace: true })} />
        </>
      )}
    </div>
  )
}
