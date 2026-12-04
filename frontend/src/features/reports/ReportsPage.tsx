import { useMutation, useQuery } from '@tanstack/react-query'
import { Download } from 'lucide-react'
import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import {
  LOSS_GROUPINGS,
  SALES_GROUPINGS,
  type LossGrouping,
  type SalesGrouping,
  type SalesReportRow,
  type WriteOffReportRow,
} from '@/shared/api/types'
import { cn } from '@/shared/lib/cn'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatAmount, formatMoney, formatPercent } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import {
  REPORTS,
  downloadReport,
  marginQuery,
  pnlQuery,
  salesReportQuery,
  writeOffReportQuery,
  type ReportName,
  type ReportParams,
} from './reportsApi'

const selectClass = 'h-10 rounded-md border border-input bg-card px-3 text-sm'
const DISCOUNT_GROUPINGS: readonly SalesGrouping[] = ['DAY', 'CASHIER']
const PNL_GROSS_PROFIT = 'pnl-gross-profit'
const PNL_OPERATING_PROFIT = 'pnl-operating-profit'

/**
 * Управленческие отчёты OWNER (FR-151–FR-157): вкладки, период (по умолчанию текущий месяц), группировка,
 * таблица с итогами и экспорт CSV. Все цифры считает сервер; на каждой вкладке — пометка FR-157.
 */
export function ReportsPage() {
  const { t } = useTranslation('reports')
  const [tab, setTab] = useState<ReportName>('sales')
  const [period, setPeriod] = useState<{ from?: string | undefined; to?: string | undefined }>({})
  const [salesGroup, setSalesGroup] = useState<SalesGrouping>('DAY')
  const [discountGroup, setDiscountGroup] = useState<SalesGrouping>('DAY')
  const [lossGroup, setLossGroup] = useState<LossGrouping>('REASON')
  const groupBy = tab === 'sales' || tab === 'gross-profit' ? salesGroup : tab === 'discounts' ? discountGroup : tab === 'write-offs' ? lossGroup : undefined
  const params: ReportParams = { ...period, groupBy }
  const exportCsv = useMutation({
    mutationFn: () => downloadReport(tab, params),
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('title')}
        description={t('description')}
        actions={
          <Button variant="outline" disabled={exportCsv.isPending} onClick={() => exportCsv.mutate()}>
            <Download className="size-4" aria-hidden="true" />
            {t('export')}
          </Button>
        }
      />
      <div role="tablist" aria-label={t('tabsLabel')} className="flex flex-wrap gap-1 border-b">
        {REPORTS.map((name) => (
          <button
            key={name}
            type="button"
            role="tab"
            aria-selected={tab === name}
            className={cn(
              '-mb-px border-b-2 px-3 py-2 text-sm font-medium',
              tab === name ? 'border-primary text-primary' : 'border-transparent text-muted-foreground hover:text-foreground',
            )}
            onClick={() => setTab(name)}
          >
            {t(`tabs.${name}`)}
          </button>
        ))}
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <FormField label={t('from')}>
          <Input type="date" value={period.from ?? ''} onChange={(event) => setPeriod({ ...period, from: event.target.value || undefined })} />
        </FormField>
        <FormField label={t('to')}>
          <Input type="date" value={period.to ?? ''} onChange={(event) => setPeriod({ ...period, to: event.target.value || undefined })} />
        </FormField>
        {(tab === 'sales' || tab === 'gross-profit') && (
          <GroupSelect value={salesGroup} options={SALES_GROUPINGS} onChange={(value) => setSalesGroup(value)} />
        )}
        {tab === 'discounts' && <GroupSelect value={discountGroup} options={DISCOUNT_GROUPINGS} onChange={(value) => setDiscountGroup(value)} />}
        {tab === 'write-offs' && <GroupSelect value={lossGroup} options={LOSS_GROUPINGS} onChange={(value) => setLossGroup(value)} />}
      </div>
      <div role="tabpanel" aria-label={t(`tabs.${tab}`)}>
        {(tab === 'sales' || tab === 'gross-profit' || tab === 'discounts') && <SalesTab name={tab} params={params} />}
        {tab === 'pnl' && <PnlTab params={params} />}
        {tab === 'margin' && <MarginTab params={params} />}
        {tab === 'write-offs' && <WriteOffTab params={params} />}
      </div>
    </div>
  )
}

function GroupSelect<T extends string>({ value, options, onChange }: { value: T; options: readonly T[]; onChange: (value: T) => void }) {
  const { t } = useTranslation('reports')
  return (
    <FormField label={t('groupBy')}>
      <select className={selectClass} value={value} onChange={(event) => onChange(event.target.value as T)}>
        {options.map((option) => (
          <option key={option} value={option}>
            {t(`groups.${option as SalesGrouping | LossGrouping}`)}
          </option>
        ))}
      </select>
    </FormField>
  )
}

/** Пометка FR-157 и период отчёта. */
function ReportFrame({ from, to, disclaimer, children }: { from: string; to: string; disclaimer: string; children: ReactNode }) {
  const { t } = useTranslation('reports')
  return (
    <div className="flex flex-col gap-3">
      <Alert variant="info">{disclaimer}</Alert>
      <p className="text-sm text-muted-foreground">{t('period', { from: formatBusinessDate(from), to: formatBusinessDate(to) })}</p>
      {children}
    </div>
  )
}

function Loading({ pending, error }: { pending: boolean; error: unknown }) {
  const { t: tc } = useTranslation()
  if (pending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (error) return <Alert variant="danger">{problemText(problemOf(error))}</Alert>
  return null
}

function useRowLabel() {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  return (grouping: SalesGrouping | LossGrouping, row: { key: string; label: string | null }) => {
    switch (grouping) {
      case 'DAY':
        return formatBusinessDate(row.key)
      case 'PAYMENT_METHOD':
        return t(`paymentMethods.${row.key as 'CASH' | 'CARD' | 'TRANSFER'}`)
      case 'REASON':
        return t(`reasons.${row.key as 'EXPIRED' | 'DAMAGED' | 'SPOILED' | 'SHORTAGE' | 'RETURN_TO_SUPPLIER' | 'RETURN_DAMAGED' | 'OTHER'}`)
      case 'CATEGORY':
        return row.key === '0' ? t('noCategory') : (row.label ?? tc('dash'))
      default:
        return row.label ?? tc('dash')
    }
  }
}

const num = 'text-right tabular-nums'
const pct = (value: string | null, dash: string) => (value === null ? dash : formatPercent(value))
const amount = (value: string | null, dash: string) => (value === null ? dash : formatAmount(value))

function SalesTab({ name, params }: { name: 'sales' | 'gross-profit' | 'discounts'; params: ReportParams }) {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  const report = useQuery(salesReportQuery(name, params))
  const label = useRowLabel()
  const data = report.data
  if (!data) return <Loading pending={report.isPending} error={report.error} />
  const product = data.groupBy === 'PRODUCT'
  const dash = tc('dash')
  const cells = (row: SalesReportRow) => {
    if (name === 'gross-profit') {
      return [amount(row.netRevenue, dash), amount(row.costOfSales, dash), amount(row.grossProfit, dash), pct(row.grossMarginPct, dash)]
    }
    if (name === 'discounts') {
      return [
        String(row.saleCount),
        amount(row.lineDiscounts, dash),
        amount(row.receiptDiscounts, dash),
        amount(row.discounts, dash),
        amount(row.returnedDiscounts, dash),
        amount(row.netDiscounts, dash),
        amount(row.markdown, dash),
      ]
    }
    return [
      String(row.saleCount),
      amount(row.grossSales, dash),
      amount(row.discounts, dash),
      amount(row.salesRevenue, dash),
      amount(row.returns, dash),
      amount(row.netRevenue, dash),
      amount(row.averageCheck, dash),
    ]
  }
  const headers =
    name === 'gross-profit'
      ? [t('columns.netRevenue'), t('columns.cost'), t('columns.grossProfit'), t('columns.margin')]
      : name === 'discounts'
        ? [
            t('columns.saleCount'),
            t('columns.lineDiscounts'),
            t('columns.receiptDiscounts'),
            t('columns.discounts'),
            t('columns.returnedDiscounts'),
            t('columns.netDiscounts'),
            t('columns.markdown'),
          ]
        : [
            t('columns.saleCount'),
            t('columns.grossSales'),
            t('columns.discounts'),
            t('columns.salesRevenue'),
            t('columns.returns'),
            t('columns.netRevenue'),
            t('columns.averageCheck'),
          ]
  return (
    <ReportFrame from={data.from} to={data.to} disclaimer={data.disclaimer}>
      {data.rows.length === 0 ? (
        <Alert variant="info">{t('empty')}</Alert>
      ) : (
        <Card className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t(`groups.${data.groupBy}`)}</TableHead>
                {product && name === 'sales' && <TableHead className="text-right">{t('columns.quantity')}</TableHead>}
                {headers.map((header) => (
                  <TableHead key={header} className="text-right">
                    {header}
                  </TableHead>
                ))}
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.rows.map((row) => (
                <TableRow key={row.key}>
                  <TableCell>{label(data.groupBy, row)}</TableCell>
                  {product && name === 'sales' && (
                    <TableCell className={num}>
                      {row.quantity && row.unit ? `${formatQuantityNumber(row.quantity, row.unit)} ${tc(`units.${row.unit}`)}` : dash}
                    </TableCell>
                  )}
                  {cells(row).map((value, index) => (
                    <TableCell key={index} className={num}>
                      {value}
                    </TableCell>
                  ))}
                </TableRow>
              ))}
              <TableRow className="font-semibold" data-testid="report-totals">
                <TableCell>{t('total')}</TableCell>
                {product && name === 'sales' && <TableCell />}
                {cells(data.totals).map((value, index) => (
                  <TableCell key={index} className={num}>
                    {value}
                  </TableCell>
                ))}
              </TableRow>
            </TableBody>
          </Table>
        </Card>
      )}
    </ReportFrame>
  )
}

function PnlTab({ params }: { params: ReportParams }) {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  const report = useQuery(pnlQuery(params))
  const data = report.data
  if (!data) return <Loading pending={report.isPending} error={report.error} />
  const line = (title: string, value: string, options: { strong?: boolean; minus?: boolean; testId?: string } = {}) => (
    <TableRow key={title} className={options.strong ? 'font-semibold' : undefined} data-testid={options.testId}>
      <TableCell className={options.minus ? 'pl-8' : undefined}>{title}</TableCell>
      <TableCell className={num}>{formatMoney(value)}</TableCell>
    </TableRow>
  )
  return (
    <ReportFrame from={data.from} to={data.to} disclaimer={data.disclaimer}>
      <Card className="max-w-2xl overflow-x-auto">
        <Table>
          <TableBody>
            {line(t('pnl.grossSales'), data.grossSales)}
            {line(t('pnl.discounts'), data.discounts, { minus: true })}
            {line(t('pnl.salesRevenue'), data.salesRevenue)}
            {line(t('pnl.returns'), data.returns, { minus: true })}
            {line(t('pnl.netRevenue'), data.netRevenue, { strong: true })}
            {line(t('pnl.costOfSales'), data.costOfSales, { minus: true })}
            {line(t('pnl.grossProfit'), data.grossProfit, { strong: true, testId: PNL_GROSS_PROFIT })}
            <TableRow>
              <TableCell className="pl-8 text-muted-foreground">{t('pnl.grossMargin')}</TableCell>
              <TableCell className={cn(num, 'text-muted-foreground')}>{pct(data.grossMarginPct, tc('dash'))}</TableCell>
            </TableRow>
            {line(t('pnl.writeOffs'), data.losses.writeOffs, { minus: true })}
            {line(t('pnl.stockCountNet'), data.losses.stockCountNet, { minus: true })}
            {line(t('pnl.losses'), data.losses.total)}
            {data.expenses.byCategory.map((item) => line(t('pnl.expenseLine', { name: item.name }), item.amount, { minus: true }))}
            {line(t('pnl.expenses'), data.expenses.total)}
            {line(t('pnl.operatingProfit'), data.operatingProfit, { strong: true, testId: PNL_OPERATING_PROFIT })}
          </TableBody>
        </Table>
      </Card>
      <p className="text-xs text-muted-foreground">{t('pnl.note')}</p>
    </ReportFrame>
  )
}

function ProfitTable({ title, rows, grouping }: { title: string; rows: SalesReportRow[]; grouping: SalesGrouping }) {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  const label = useRowLabel()
  const dash = tc('dash')
  return (
    <section className="flex flex-col gap-2">
      <h2 className="text-lg font-semibold">{title}</h2>
      {rows.length === 0 ? (
        <Alert variant="info">{t('empty')}</Alert>
      ) : (
        <Card className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t(`groups.${grouping}`)}</TableHead>
                <TableHead className="text-right">{t('columns.netRevenue')}</TableHead>
                <TableHead className="text-right">{t('columns.cost')}</TableHead>
                <TableHead className="text-right">{t('columns.grossProfit')}</TableHead>
                <TableHead className="text-right">{t('columns.margin')}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((row) => (
                <TableRow key={row.key}>
                  <TableCell>{label(grouping, row)}</TableCell>
                  <TableCell className={num}>{formatAmount(row.netRevenue)}</TableCell>
                  <TableCell className={num}>{formatAmount(row.costOfSales)}</TableCell>
                  <TableCell className={num}>{formatAmount(row.grossProfit)}</TableCell>
                  <TableCell className={num}>{pct(row.grossMarginPct, dash)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
    </section>
  )
}

function MarginTab({ params }: { params: ReportParams }) {
  const { t } = useTranslation('reports')
  const report = useQuery(marginQuery(params))
  const data = report.data
  if (!data) return <Loading pending={report.isPending} error={report.error} />
  return (
    <ReportFrame from={data.from} to={data.to} disclaimer={data.disclaimer}>
      <div className="grid gap-4 xl:grid-cols-2">
        <ProfitTable title={t('margin.topByProfit')} rows={data.topByProfit} grouping="PRODUCT" />
        <ProfitTable title={t('margin.topByRevenue')} rows={data.topByRevenue} grouping="PRODUCT" />
      </div>
      <ProfitTable title={t('margin.categories')} rows={data.categories} grouping="CATEGORY" />
    </ReportFrame>
  )
}

function WriteOffTab({ params }: { params: ReportParams }) {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  const report = useQuery(writeOffReportQuery(params))
  const label = useRowLabel()
  const data = report.data
  if (!data) return <Loading pending={report.isPending} error={report.error} />
  const product = data.groupBy === 'PRODUCT'
  const qty = (row: WriteOffReportRow) =>
    row.quantity && row.unit ? `${formatQuantityNumber(row.quantity, row.unit)} ${tc(`units.${row.unit}`)}` : tc('dash')
  return (
    <ReportFrame from={data.from} to={data.to} disclaimer={data.disclaimer}>
      {data.rows.length === 0 ? (
        <Alert variant="info">{t('empty')}</Alert>
      ) : (
        <Card className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t(`groups.${data.groupBy}`)}</TableHead>
                {product && <TableHead className="text-right">{t('columns.quantity')}</TableHead>}
                <TableHead className="text-right">{t('columns.documents')}</TableHead>
                <TableHead className="text-right">{t('columns.cost')}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.rows.map((row) => (
                <TableRow key={row.key}>
                  <TableCell>{label(data.groupBy, row)}</TableCell>
                  {product && <TableCell className={num}>{qty(row)}</TableCell>}
                  <TableCell className={num}>{row.documents}</TableCell>
                  <TableCell className={num}>{formatAmount(row.cost)}</TableCell>
                </TableRow>
              ))}
              <TableRow className="font-semibold" data-testid="report-totals">
                <TableCell>{t('total')}</TableCell>
                {product && <TableCell />}
                <TableCell />
                <TableCell className={num}>{formatAmount(data.totalCost)}</TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </Card>
      )}
      <p className="text-xs text-muted-foreground">{t('writeOffNote')}</p>
    </ReportFrame>
  )
}
