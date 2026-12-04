import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { ReturnableLine, ReturnCondition } from '@/shared/api/types'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { RadioGroup, RadioGroupItem } from '@/shared/ui/radio-group'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { parseReturnQuantity, previewRefund } from './returnMath'
import { returnableQuery, returnKeys, postReturn } from './returnsApi'

export const RETURN_TOTAL_TEST_ID = 'return-total'

interface LineState {
  selected: boolean
  quantity: string
  condition: ReturnCondition
}

/**
 * P15. Оформление возврата по чеку (FR-111–FR-117): строки чека с проданным и уже возвращённым, количество,
 * состояние и предварительная сумма. Окно и «только сегодня» проверяет сервер; ключ идемпотентности живёт до
 * успешного проведения, поэтому повторное нажатие после сбоя сети не создаст второй возврат (AC-RET-09).
 */
export function NewReturnPage() {
  const { t } = useTranslation('returns')
  const { t: ts } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const [params] = useSearchParams()
  const saleId = Number(params.get('saleId'))
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const query = useQuery({ ...returnableQuery(saleId), enabled: Number.isInteger(saleId) && saleId > 0 })
  const [lines, setLines] = useState<Record<number, LineState>>({})
  const [comment, setComment] = useState('')
  const [error, setError] = useState<string | null>(null)
  const key = useRef(crypto.randomUUID())
  const sale = query.data

  const stateOf = (line: ReturnableLine): LineState =>
    lines[line.saleItemId] ?? { selected: false, quantity: formatQuantityNumber(line.returnableQty, line.unit), condition: 'SALEABLE' }
  const update = (line: ReturnableLine, patch: Partial<LineState>) =>
    setLines((current) => ({ ...current, [line.saleItemId]: { ...stateOf(line), ...patch } }))

  const open = sale ? sale.lines.filter((line) => new Big(line.returnableQty).gt(0)) : []
  const evaluated = open.map((line) => {
    const state = stateOf(line)
    const quantity = state.selected ? parseReturnQuantity(state.quantity.replace(/\s/g, ''), line.unit) : null
    const tooBig = quantity !== null && quantity.gt(line.returnableQty)
    const refund =
      quantity && !tooBig ? previewRefund(line.lineTotal, line.returnedAmount, line.soldQty, line.returnedQty, quantity) : null
    return { line, state, quantity, tooBig, refund }
  })
  const chosen = evaluated.filter((e) => e.state.selected)
  const valid = chosen.length > 0 && chosen.every((e) => e.quantity !== null && !e.tooBig)
  const total = chosen.reduce((sum, e) => (e.refund ? sum.plus(e.refund) : sum), new Big(0))

  const submit = useMutation({
    mutationFn: () =>
      postReturn(
        {
          saleId,
          ...(comment.trim() ? { reasonComment: comment.trim() } : {}),
          lines: chosen.map((e) => ({
            saleItemId: e.line.saleItemId,
            quantity: (e.quantity ?? new Big(0)).toString(),
            condition: e.state.condition,
          })),
        },
        key.current,
      ),
    onSuccess: (doc) => {
      key.current = crypto.randomUUID()
      void queryClient.invalidateQueries({ queryKey: returnKeys.all })
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('form.posted', { number: doc.number }))
      void navigate(`/returns/${doc.id}`)
    },
    onError: (failure) => {
      const problem = problemOf(failure)
      // Ответ по существу (количество, окно, права) — новый ключ для исправленного запроса; сбой сети — тот же ключ
      if (problem.status > 0) key.current = crypto.randomUUID()
      if (problem.code === 'RETURN_QTY_EXCEEDED') void query.refetch()
      setError(problemText(problem))
    },
  })

  const header = (
    <Button asChild variant="outline">
      <Link to="/returns">{t('form.back')}</Link>
    </Button>
  )

  if (!Number.isInteger(saleId) || saleId <= 0) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader title={t('find.title')} actions={header} />
        <Alert variant="danger">{t('find.noSale')}</Alert>
      </div>
    )
  }
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError || !sale) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader title={t('find.title')} actions={header} />
        <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-4 pb-24 sm:pb-0">
      <PageHeader
        title={t('form.title', { number: sale.saleNumber })}
        description={t('form.description', {
          date: formatBusinessDate(sale.saleDate),
          method: ts(`payment.methods.${sale.paymentMethod}`),
          total: formatMoney(sale.saleTotal),
        })}
        actions={
          <div className="flex gap-2">
            <Button asChild variant="outline">
              <Link to={`/sales/${sale.saleId}`}>{t('form.toSale')}</Link>
            </Button>
            {header}
          </div>
        }
      />
      {sale.previousReturns.length > 0 && (
        <Card>
          <CardContent className="pt-4 text-sm">
            <p className="font-medium">{t('form.previous')}</p>
            <ul className="mt-1 flex flex-col gap-0.5">
              {sale.previousReturns.map((previous) => (
                <li key={previous.id}>
                  <Link className="text-primary underline-offset-4 hover:underline" to={`/returns/${previous.id}`}>
                    {t('form.previousItem', {
                      number: previous.number,
                      date: formatBusinessDate(previous.businessDate),
                      amount: formatMoney(previous.refundAmount),
                    })}
                  </Link>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      )}
      {sale.windowExpired ? (
        <Alert variant="warning">{t('form.windowExpired', { days: sale.windowDays, date: formatBusinessDate(sale.lastReturnDay) })}</Alert>
      ) : open.length === 0 ? (
        <Alert variant="info">{t('form.allReturned')}</Alert>
      ) : (
        <>
          <p className="text-sm text-muted-foreground">{t('form.window', { date: formatBusinessDate(sale.lastReturnDay) })}</p>
          <div>
            <Button
              variant="outline"
              size="sm"
              onClick={() =>
                setLines(
                  Object.fromEntries(
                    open.map((line) => [
                      line.saleItemId,
                      { ...stateOf(line), selected: true, quantity: formatQuantityNumber(line.returnableQty, line.unit) },
                    ]),
                  ),
                )
              }
            >
              {t('form.returnAll')}
            </Button>
          </div>
          <Card className="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('form.columns.return')}</TableHead>
                  <TableHead>{t('form.columns.product')}</TableHead>
                  <TableHead className="text-right">{t('form.columns.sold')}</TableHead>
                  <TableHead className="text-right">{t('form.columns.returned')}</TableHead>
                  <TableHead>{t('form.columns.quantity')}</TableHead>
                  <TableHead>{t('form.columns.condition')}</TableHead>
                  <TableHead className="text-right">{t('form.columns.refund')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {evaluated.map(({ line, state, quantity, tooBig, refund }) => {
                  const saleableLimit = new Big(line.saleableLimit)
                  const allExpired = saleableLimit.eq(0)
                  const partlyExpired = !allExpired && quantity !== null && quantity.gt(saleableLimit)
                  const unit = tc(`units.${line.unit}`)
                  return (
                    <TableRow key={line.saleItemId}>
                      <TableCell>
                        <input
                          type="checkbox"
                          className="size-4"
                          aria-label={line.productName}
                          checked={state.selected}
                          onChange={(event) => update(line, { selected: event.target.checked })}
                        />
                      </TableCell>
                      <TableCell className="font-medium">{line.productName}</TableCell>
                      <TableCell className="text-right tabular-nums">
                        {formatQuantityNumber(line.soldQty, line.unit)} {unit}
                      </TableCell>
                      <TableCell className="text-right tabular-nums">
                        {formatQuantityNumber(line.returnedQty, line.unit)} {unit}
                      </TableCell>
                      <TableCell>
                        <Input
                          className="w-24"
                          inputMode="decimal"
                          aria-label={`${t('form.columns.quantity')}: ${line.productName}`}
                          disabled={!state.selected}
                          value={state.quantity}
                          onChange={(event) => update(line, { quantity: event.target.value })}
                        />
                        {state.selected && quantity === null && (
                          <p className="mt-1 text-xs text-destructive">{t('form.quantityInvalid')}</p>
                        )}
                        {tooBig && (
                          <p className="mt-1 text-xs text-destructive">
                            {t('form.quantityTooBig', { max: `${formatQuantityNumber(line.returnableQty, line.unit)} ${unit}` })}
                          </p>
                        )}
                      </TableCell>
                      <TableCell>
                        <RadioGroup
                          className="flex flex-col gap-1"
                          value={allExpired ? 'DAMAGED' : state.condition}
                          disabled={!state.selected || allExpired}
                          onValueChange={(value) => update(line, { condition: value as ReturnCondition })}
                        >
                          {(['SALEABLE', 'DAMAGED'] as const).map((condition) => (
                            <label key={condition} className="flex items-center gap-2 text-sm">
                              <RadioGroupItem value={condition} />
                              {condition === 'SALEABLE' ? t('form.saleable') : t('form.damaged')}
                            </label>
                          ))}
                        </RadioGroup>
                        {allExpired && <p className="mt-1 text-xs text-warning-fg">{t('form.expiredForced')}</p>}
                        {partlyExpired && state.condition === 'SALEABLE' && (
                          <p className="mt-1 text-xs text-warning-fg">
                            {t('form.expiredPartly', { qty: `${formatQuantityNumber(line.saleableLimit, line.unit)} ${unit}` })}
                          </p>
                        )}
                      </TableCell>
                      <TableCell className="text-right tabular-nums">{refund ? formatMoney(refund) : tc('dash')}</TableCell>
                    </TableRow>
                  )
                })}
              </TableBody>
            </Table>
          </Card>
          <label className="flex flex-col gap-1.5 text-sm font-medium">
            {t('form.comment')}
            <Input maxLength={500} value={comment} onChange={(event) => setComment(event.target.value)} />
          </label>
          {error && <Alert variant="danger">{error}</Alert>}
          <Card className="fixed inset-x-0 bottom-0 z-10 rounded-none sm:static sm:rounded-lg">
            <CardContent className="flex flex-wrap items-center justify-between gap-3 pt-4">
              <div>
                <p className="text-lg font-semibold">
                  {t('form.total')}: <span data-testid={RETURN_TOTAL_TEST_ID} className="tabular-nums">{formatMoney(total)}</span>
                </p>
                <p className="text-sm text-muted-foreground">
                  {t('form.method', { method: ts(`payment.methods.${sale.paymentMethod}`) })} · {t('form.preliminary')}
                </p>
              </div>
              <Button disabled={!valid || submit.isPending} onClick={() => submit.mutate()}>
                {submit.isPending ? t('form.submitting') : t('form.submit')}
              </Button>
            </CardContent>
          </Card>
          {!valid && chosen.length === 0 && <p className="text-sm text-muted-foreground">{t('form.nothing')}</p>}
        </>
      )}
    </div>
  )
}
