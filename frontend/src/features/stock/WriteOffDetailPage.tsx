import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import { isOwnerWriteOffView, type WriteOffView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/shared/ui/alert-dialog'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { stockKeys, writeOffQuery } from './stockApi'

/** Проведённое списание: только просмотр; OWNER может отменить (FR-125, BR-104). */
export function WriteOffDetailPage() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const id = Number(useParams().id)
  const { isOwner } = useAccess()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const key = useRef(crypto.randomUUID())
  const query = useQuery(writeOffQuery(id))
  const doc = query.data

  const reverse = useMutation({
    mutationFn: () =>
      call<WriteOffView>(
        api.POST('/api/v1/write-offs/{id}/reverse', { params: { path: { id }, header: { 'Idempotency-Key': key.current } } }),
      ),
    onSuccess: (reversal) => {
      void queryClient.invalidateQueries({ queryKey: stockKeys.writeOffs })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('writeOffs.reversed'))
      void navigate(`/write-offs/${reversal.id}`)
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError || !doc) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  const owner = isOwnerWriteOffView(doc)

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={`${t('writeOffs.title')} ${t('writeOffs.number', { number: doc.number })}`}
        description={`${t(`writeOffs.kind.${doc.kind}`)} · ${formatInstant(doc.postedAt)}`}
        actions={
          <div className="flex flex-wrap gap-2">
            <Button asChild variant="outline">
              <Link to="/write-offs">{t('writeOffs.back')}</Link>
            </Button>
            {isOwner && doc.status === 'POSTED' && doc.kind !== 'REVERSAL' && doc.kind !== 'RETURN_DAMAGED' && (
              <AlertDialog>
                <AlertDialogTrigger asChild>
                  <Button variant="outline">{t('writeOffs.reverse')}</Button>
                </AlertDialogTrigger>
                <AlertDialogContent>
                  <AlertDialogTitle>{t('writeOffs.reverseTitle')}</AlertDialogTitle>
                  <AlertDialogDescription>{t('writeOffs.reverseDescription')}</AlertDialogDescription>
                  <AlertDialogFooter>
                    <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
                    <AlertDialogAction onClick={() => reverse.mutate()}>{t('writeOffs.reverse')}</AlertDialogAction>
                  </AlertDialogFooter>
                </AlertDialogContent>
              </AlertDialog>
            )}
          </div>
        }
      />
      <div className="flex flex-wrap items-center gap-2">
        <Badge variant={doc.status === 'REVERSED' ? 'warning' : 'success'}>{t(`writeOffs.status.${doc.status}`)}</Badge>
        {doc.reversedWriteOffId !== null && (
          <Link className="text-sm text-primary underline-offset-4 hover:underline" to={`/write-offs/${doc.reversedWriteOffId}`}>
            {t('writeOffs.reversalOf')}
          </Link>
        )}
        {isOwnerWriteOffView(doc) && <span className="ml-auto text-lg font-semibold tabular-nums">{formatMoney(doc.totalCost)}</span>}
      </div>
      <Card className="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('writeOffs.columns.product')}</TableHead>
              <TableHead>{t('writeOffs.columns.batch')}</TableHead>
              <TableHead className="text-right">{t('writeOffs.columns.quantity')}</TableHead>
              <TableHead>{t('writeOffs.columns.reason')}</TableHead>
              <TableHead>{t('writeOffs.columns.comment')}</TableHead>
              {owner && <TableHead className="text-right">{t('writeOffs.columns.unitCost')}</TableHead>}
              {owner && <TableHead className="text-right">{t('writeOffs.columns.cost')}</TableHead>}
            </TableRow>
          </TableHeader>
          <TableBody>
            {doc.lines.map((line) => (
              <TableRow key={line.lineNo}>
                <TableCell>
                  <Link className="text-primary underline-offset-4 hover:underline" to={`/catalog/products/${line.productId}?tab=batches`}>
                    {line.productName}
                  </Link>
                </TableCell>
                <TableCell className="font-mono">{line.batchNumber !== null ? t('writeOffs.number', { number: line.batchNumber }) : tc('dash')}</TableCell>
                <TableCell className="text-right tabular-nums">
                  {formatQuantityNumber(line.quantity, line.unit)} {tc(`units.${line.unit}`)}
                </TableCell>
                <TableCell>{t(`writeOffs.reason.${line.reason}`)}</TableCell>
                <TableCell>{line.comment ?? tc('dash')}</TableCell>
                {'unitCost' in line && <TableCell className="text-right tabular-nums">{formatMoney(line.unitCost)}</TableCell>}
                {'costAmount' in line && <TableCell className="text-right tabular-nums">{formatMoney(line.costAmount)}</TableCell>}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
    </div>
  )
}
