import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { formatBusinessDate, todayBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Card, CardContent } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { savedQuery } from './expiryApi'
import { useQty } from './riskFormat'
import { LevelBadge } from './RiskParts'

function monthStart(today: string): string {
  return `${today.slice(0, 7)}-01`
}

/** «Сохранено от просрочки» (FR-186, BR-167, AC-RISK-07): только OWNER, с формулой и пометкой «оценка». */
export function SavedTab() {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const qty = useQty()
  const today = todayBusinessDate()
  const [from, setFrom] = useState(monthStart(today))
  const [to, setTo] = useState(today)
  const valid = from !== '' && to !== '' && from <= to
  const query = useQuery({ ...savedQuery(from, to), enabled: valid })
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap gap-4">
        <FormField label={t('saved.from')}>
          <Input type="date" value={from} max={to} onChange={(event) => setFrom(event.target.value)} />
        </FormField>
        <FormField label={t('saved.to')}>
          <Input type="date" value={to} min={from} onChange={(event) => setTo(event.target.value)} />
        </FormField>
      </div>
      <Alert variant="info">
        <p>{t('saved.formula')}</p>
        <p>{t('saved.estimate')}</p>
      </Alert>
      {query.isPending && valid && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {query.data && (
        <>
          <p className="text-lg font-semibold" data-testid="expiry-saved-total">
            {t('saved.total', { value: formatMoney(query.data.total) })}
          </p>
          {query.data.rows.length === 0 ? (
            <p className="text-muted-foreground">{t('saved.empty')}</p>
          ) : (
            <Card>
              <CardContent className="pt-4">
                <Table>
                  <TableHeader>
                    <TableRow>
                      <TableHead>{t('columns.product')}</TableHead>
                      <TableHead>{t('columns.level')}</TableHead>
                      <TableHead>{t('saved.columns.eventDate')}</TableHead>
                      <TableHead className="text-right">{t('saved.columns.riskQty')}</TableHead>
                      <TableHead className="text-right">{t('saved.columns.soldAfter')}</TableHead>
                      <TableHead className="text-right">{t('saved.columns.counted')}</TableHead>
                      <TableHead className="text-right">{t('saved.columns.saved')}</TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {query.data.rows.map((row) => (
                      <TableRow key={`${row.batchId}-${row.level}`}>
                        <TableCell>
                          <div className="flex flex-col">
                            <span className="font-medium">{row.productName}</span>
                            <span className="text-xs text-muted-foreground">{t('batchNumber', { number: row.batchNumber })}</span>
                          </div>
                        </TableCell>
                        <TableCell>
                          <LevelBadge level={row.level} />
                        </TableCell>
                        <TableCell className="tabular-nums">{formatBusinessDate(row.eventDate)}</TableCell>
                        <TableCell className="text-right tabular-nums">{qty(row.riskQtyAtEvent, row.unit)}</TableCell>
                        <TableCell className="text-right tabular-nums">{qty(row.soldAfter, row.unit)}</TableCell>
                        <TableCell className="text-right tabular-nums">{qty(row.counted, row.unit)}</TableCell>
                        <TableCell className="text-right tabular-nums">{formatMoney(row.saved)}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </CardContent>
            </Card>
          )}
        </>
      )}
    </div>
  )
}
