import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { productBatchesQuery, queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import { WRITE_OFF_REASONS, type BatchView, type ProductView, type WriteOffReason, type WriteOffView } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { ProductSearch } from './ProductSearch'
import { stockKeys } from './stockApi'

interface Line {
  batch: BatchView
  product: ProductView
  quantity: string
  reason: WriteOffReason
  comment: string
}

const selectClass = 'h-10 rounded-md border border-input bg-card px-3 text-sm'

/** Новое списание (FR-121): партия выбирается явно (BR-034), проводится сразу с ключом идемпотентности. */
export function WriteOffFormPage() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const key = useRef(crypto.randomUUID())
  const [product, setProduct] = useState<ProductView | null>(null)
  const [batchId, setBatchId] = useState<number | null>(null)
  const [quantity, setQuantity] = useState('')
  const [reason, setReason] = useState<WriteOffReason>('DAMAGED')
  const [comment, setComment] = useState('')
  const [lines, setLines] = useState<Line[]>([])
  const batches = useQuery({ ...productBatchesQuery(product?.id ?? 0, false), enabled: product !== null })
  const batch = batches.data?.find((item) => item.id === batchId) ?? null
  const quantityValid = /^\d+([.,]\d{1,3})?$/.test(quantity.trim()) && new Big(quantity.trim().replace(',', '.')).gt(0)

  const post = useMutation({
    mutationFn: () =>
      call<WriteOffView>(
        api.POST('/api/v1/write-offs', {
          params: { header: { 'Idempotency-Key': key.current } },
          body: {
            lines: lines.map((line) => ({
              batchId: line.batch.id,
              quantity: line.quantity,
              reason: line.reason,
              ...(line.comment.trim() ? { comment: line.comment.trim() } : {}),
            })),
          },
        }),
      ),
    onSuccess: (doc) => {
      void queryClient.invalidateQueries({ queryKey: stockKeys.writeOffs })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('writeOffForm.posted'))
      void navigate(`/write-offs/${doc.id}`)
    },
    onError: (error) => {
      // Исправленный запрос — уже другой запрос: новый ключ, иначе сервер ответит IDEMPOTENCY_CONFLICT
      key.current = crypto.randomUUID()
      toast.error(problemText(problemOf(error)))
    },
  })

  const addLine = () => {
    if (!product || !batch || !quantityValid) return
    setLines([...lines, { batch, product, quantity: quantity.trim().replace(',', '.'), reason, comment }])
    setBatchId(null)
    setQuantity('')
    setComment('')
  }

  const batchLabel = (item: BatchView) => {
    const qty = `${formatQuantityNumber(item.qtyOnHand, product?.unit ?? 'PCS')} ${tc(`units.${product?.unit ?? 'PCS'}`)}`
    const base = item.expiryDate
      ? t('writeOffForm.batchOption', { number: item.number, expiry: formatBusinessDate(item.expiryDate), qty })
      : t('writeOffForm.batchOptionNoExpiry', { number: item.number, qty })
    const flags = [item.status === 'BLOCKED' ? t('writeOffForm.blocked') : null, item.expired ? t('writeOffForm.expired') : null]
    return [base, ...flags.filter(Boolean)].join(' · ')
  }

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('writeOffForm.title')}
        actions={
          <Button asChild variant="outline">
            <Link to="/write-offs">{t('writeOffs.back')}</Link>
          </Button>
        }
      />
      <Card>
        <CardContent className="grid gap-4 pt-4 md:grid-cols-2">
          <div className="md:col-span-2">
            {product ? (
              <div className="flex items-center justify-between gap-2 rounded-md border px-3 py-2">
                <span className="font-medium">{product.name}</span>
                <Button
                  variant="ghost"
                  onClick={() => {
                    setProduct(null)
                    setBatchId(null)
                  }}
                >
                  {t('writeOffForm.remove')}
                </Button>
              </div>
            ) : (
              <ProductSearch label={t('writeOffForm.product')} onPick={setProduct} />
            )}
          </div>
          {product && (
            <>
              <FormField label={t('writeOffForm.batch')}>
                <select className={selectClass} value={batchId ?? ''} onChange={(event) => setBatchId(Number(event.target.value) || null)}>
                  <option value="">{tc('dash')}</option>
                  {(batches.data ?? []).map((item) => (
                    <option key={item.id} value={item.id}>
                      {batchLabel(item)}
                    </option>
                  ))}
                </select>
              </FormField>
              <FormField label={t('writeOffForm.quantity')}>
                <Input inputMode="decimal" value={quantity} onChange={(event) => setQuantity(event.target.value)} />
              </FormField>
              <FormField label={t('writeOffForm.reason')}>
                <select className={selectClass} value={reason} onChange={(event) => setReason(event.target.value as WriteOffReason)}>
                  {WRITE_OFF_REASONS.map((item) => (
                    <option key={item} value={item}>
                      {t(`writeOffs.reason.${item}`)}
                    </option>
                  ))}
                </select>
              </FormField>
              <FormField label={t('writeOffForm.comment')} hint={t('writeOffForm.commentHint')}>
                <Input value={comment} maxLength={500} onChange={(event) => setComment(event.target.value)} />
              </FormField>
              {batches.data && batches.data.length === 0 && (
                <Alert variant="info" className="md:col-span-2">
                  {t('writeOffForm.noBatches')}
                </Alert>
              )}
              <div className="md:col-span-2">
                <Button variant="outline" disabled={!batch || !quantityValid} onClick={addLine}>
                  {t('writeOffForm.addLine')}
                </Button>
              </div>
            </>
          )}
        </CardContent>
      </Card>
      <h2 className="text-lg font-semibold">{t('writeOffForm.lines')}</h2>
      {lines.length === 0 ? (
        <Alert variant="info">{t('writeOffForm.noLines')}</Alert>
      ) : (
        <Card className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t('writeOffs.columns.product')}</TableHead>
                <TableHead>{t('writeOffs.columns.batch')}</TableHead>
                <TableHead className="text-right">{t('writeOffs.columns.quantity')}</TableHead>
                <TableHead>{t('writeOffs.columns.reason')}</TableHead>
                <TableHead>{t('writeOffs.columns.comment')}</TableHead>
                <TableHead />
              </TableRow>
            </TableHeader>
            <TableBody>
              {lines.map((line, index) => (
                <TableRow key={`${line.batch.id}-${index}`}>
                  <TableCell>{line.product.name}</TableCell>
                  <TableCell className="font-mono">{t('writeOffs.number', { number: line.batch.number })}</TableCell>
                  <TableCell className="text-right tabular-nums">
                    {formatQuantityNumber(line.quantity, line.product.unit)} {tc(`units.${line.product.unit}`)}
                  </TableCell>
                  <TableCell>{t(`writeOffs.reason.${line.reason}`)}</TableCell>
                  <TableCell>{line.comment || tc('dash')}</TableCell>
                  <TableCell>
                    <Button variant="ghost" onClick={() => setLines(lines.filter((_, i) => i !== index))}>
                      {t('writeOffForm.remove')}
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      <div>
        <Button disabled={lines.length === 0 || post.isPending} onClick={() => post.mutate()}>
          {t('writeOffForm.post')}
        </Button>
      </div>
    </div>
  )
}
