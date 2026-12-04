import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { WriteOffView } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle, DialogTrigger } from '@/shared/ui/dialog'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { expiredPreviewQuery, stockKeys } from './stockApi'

/** Массовое списание истёкших (FR-123, BR-106): предпросмотр и подтверждение с числом партий. */
export function BulkExpiredDialog() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const [open, setOpen] = useState(false)
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const key = useRef(crypto.randomUUID())
  const preview = useQuery({ ...expiredPreviewQuery(), enabled: open })
  const data = preview.data

  const post = useMutation({
    mutationFn: (expectedBatchCount: number) =>
      call<WriteOffView>(
        api.POST('/api/v1/write-offs/bulk-expired', {
          params: { header: { 'Idempotency-Key': key.current } },
          body: { expectedBatchCount },
        }),
      ),
    onSuccess: (doc) => {
      key.current = crypto.randomUUID()
      void queryClient.invalidateQueries({ queryKey: stockKeys.writeOffs })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('bulk.posted'))
      setOpen(false)
      void navigate(`/write-offs/${doc.id}`)
    },
    onError: (error) => {
      const problem = problemOf(error)
      if (problem.code === 'BATCH_SET_CHANGED') {
        key.current = crypto.randomUUID()
        toast.error(t('bulk.changed'))
        void preview.refetch()
        return
      }
      toast.error(problemText(problem))
    },
  })

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <Button variant="outline">{t('writeOffs.bulkExpired')}</Button>
      </DialogTrigger>
      <DialogContent className="max-w-3xl">
        <DialogHeader>
          <DialogTitle>{t('bulk.title')}</DialogTitle>
          <DialogDescription>{t('bulk.description')}</DialogDescription>
        </DialogHeader>
        {preview.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
        {preview.isError && <Alert variant="danger">{problemText(problemOf(preview.error))}</Alert>}
        {data && data.batchCount === 0 && <Alert variant="info">{t('bulk.none')}</Alert>}
        {data && data.batchCount > 0 && (
          <>
            <p className="font-medium">{t('bulk.summary', { count: data.batchCount, total: formatMoney(data.totalCost) })}</p>
            <div className="max-h-80 overflow-auto rounded-md border">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>{t('writeOffs.columns.product')}</TableHead>
                    <TableHead>{t('writeOffs.columns.batch')}</TableHead>
                    <TableHead className="text-right">{t('writeOffs.columns.quantity')}</TableHead>
                    <TableHead className="text-right">{t('writeOffs.columns.cost')}</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {data.batches.map((item) => (
                    <TableRow key={item.batchId}>
                      <TableCell>{item.productName}</TableCell>
                      <TableCell className="whitespace-nowrap tabular-nums">
                        {t('writeOffs.number', { number: item.batchNumber })} · {formatBusinessDate(item.expiryDate)}
                      </TableCell>
                      <TableCell className="text-right tabular-nums">
                        {formatQuantityNumber(item.quantity, item.unit)} {tc(`units.${item.unit}`)}
                      </TableCell>
                      <TableCell className="text-right tabular-nums">{formatMoney(item.costAmount)}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </div>
          </>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => setOpen(false)}>
            {tc('actions.cancel')}
          </Button>
          {data && data.batchCount > 0 && (
            <Button disabled={post.isPending} onClick={() => post.mutate(data.batchCount)}>
              {t('bulk.confirm', { count: data.batchCount })}
            </Button>
          )}
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
