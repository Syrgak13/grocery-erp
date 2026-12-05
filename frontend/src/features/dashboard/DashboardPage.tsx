import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { DashboardFigures, ExpiryLists, ReplenishmentSummary, RiskSummary, OwnerDashboardResponse, ReconciliationIssue, ReconciliationView, StockValueView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { toast } from '@/shared/ui/toast'

export const DASH_RETURNS_TEST_ID = 'dash-returns-today'
export const DASH_EXPIRY_TEST_ID = 'dash-expiry'
export const DASH_REPLENISHMENT_TEST_ID = 'dash-replenishment'

const dashboardKeys = {
  value: ['dashboard', 'stock-value'] as const,
  owner: ['dashboard', 'owner'] as const,
  reconciliation: ['dashboard', 'reconciliation'] as const,
  expiry: ['expiry', 'dashboard'] as const,
  expiryStaff: ['expiry', 'dashboard', 'staff'] as const,
  replenishment: ['replenishment', 'dashboard'] as const,
}

/**
 * Панель. OWNER: стоимость склада по средней (FR-076) и баннер ночной сверки (FR-075).
 * Продажи, сроки и пополнение — виджетами ниже; цифры только с сервера (D-044).
 */
export function DashboardPage() {
  const { t } = useTranslation()
  const { isOwner } = useAccess()
  if (!isOwner) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader title={t('placeholder.todayTitle')} description={t('placeholder.todayDescription')} />
        <StaffExpiryCard />
      </div>
    )
  }
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('placeholder.dashboardTitle')} description={t('placeholder.dashboardDescription')} />
      <ReconciliationBanner />
      <SalesWidgets />
      <div className="grid gap-4 md:grid-cols-2">
        <StockValueCard />
        <ExpiryRiskCard />
        <ReplenishmentCard />
        <Card>
          <CardHeader>
            <h2 className="text-lg font-semibold">{t('placeholder.gettingStarted')}</h2>
          </CardHeader>
          <CardContent>
            <ol className="flex list-decimal flex-col gap-2 pl-5 text-sm">
              <li>
                <Link className="text-primary underline-offset-4 hover:underline" to="/staff">
                  {t('placeholder.stepStaff')}
                </Link>
              </li>
              <li>
                <Link className="text-primary underline-offset-4 hover:underline" to="/settings">
                  {t('placeholder.stepSettings')}
                </Link>
              </li>
              <li className="text-muted-foreground">{t('placeholder.stepLater')}</li>
            </ol>
          </CardContent>
        </Card>
      </div>
    </div>
  )
}

function StockValueCard() {
  const { t } = useTranslation('stock')
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: dashboardKeys.value,
    queryFn: () => call<StockValueView>(api.GET('/api/v1/stock/value')),
  })
  return (
    <Card>
      <CardContent className="flex flex-col gap-1 pt-4">
        <p className="text-sm text-muted-foreground">{t('dashboard.stockValue')}</p>
        {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
        {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
        {query.data && (
          <>
            <p className="text-2xl font-semibold tabular-nums">{formatMoney(query.data.totalValue)}</p>
            <p className="text-xs text-muted-foreground">{t('dashboard.stockValueHint', { count: query.data.productCount })}</p>
          </>
        )}
      </CardContent>
    </Card>
  )
}

function ReconciliationBanner() {
  const { t } = useTranslation('stock')
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: dashboardKeys.reconciliation,
    queryFn: async () => {
      const { data, error, response } = await api.GET('/api/v1/stock/reconciliation/latest')
      if (response.status === 204) return null
      return call<ReconciliationView>(Promise.resolve({ data, error, response }))
    },
  })
  const run = useMutation({
    mutationFn: () => call<ReconciliationView>(api.POST('/api/v1/stock/reconciliation')),
    onSuccess: (result) => queryClient.setQueryData(dashboardKeys.reconciliation, result),
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  if (query.isPending) return null
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  const result = query.data
  const action = (
    <Button size="sm" variant="outline" disabled={run.isPending} onClick={() => run.mutate()}>
      {t('dashboard.runNow')}
    </Button>
  )
  const title = <h2 className="font-semibold">{t('dashboard.reconciliation')}</h2>

  if (!result || result.issueCount === 0) {
    return (
      <Alert variant="info">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            {title}
            <p>{result ? t('dashboard.reconciliationOk', { date: formatInstant(result.finishedAt) }) : t('dashboard.reconciliationNever')}</p>
          </div>
          {action}
        </div>
      </Alert>
    )
  }
  return (
    <Alert variant="danger">
      <div className="flex flex-col gap-2">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            {title}
            <p>{t('dashboard.reconciliationIssues', { count: result.issueCount, date: formatInstant(result.finishedAt) })}</p>
          </div>
          {action}
        </div>
        <ul className="list-disc pl-5 text-sm">
          {result.issues.map((issue, index) => (
            <li key={`${issue.kind}-${issue.productId}-${issue.batchId ?? 0}-${index}`}>{issueText(issue, t)}</li>
          ))}
        </ul>
      </div>
    </Alert>
  )
}

function issueText(issue: ReconciliationIssue, t: (key: 'dashboard.issueBatch' | 'dashboard.issueProduct', params: Record<string, unknown>) => string) {
  const params = { product: issue.productName ?? `#${issue.productId}`, batch: issue.batchNumber, expected: issue.expected, actual: issue.actual }
  return issue.kind === 'BATCH_VS_MOVEMENTS' ? t('dashboard.issueBatch', params) : t('dashboard.issueProduct', params)
}

/**
 * Виджеты продаж OWNER (FR-171): сегодня против того же дня прошлой недели и месяц до сегодня. Цифры считает
 * сервер тем же расчётом, что и отчёт о продажах (AC-DASH-01); на клиенте — только сравнение для подписи.
 */
function SalesWidgets() {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: dashboardKeys.owner,
    queryFn: () => call<OwnerDashboardResponse>(api.GET('/api/v1/dashboard/owner')),
    // Продажи идут на кассе: при каждом открытии панели цифры перечитываются
    staleTime: 0,
  })
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  const data = query.data
  const max = data.monthDays.reduce((top, day) => (new Big(day.salesRevenue).gt(top) ? new Big(day.salesRevenue) : top), new Big(0))
  return (
    <section className="flex flex-col gap-3" aria-label={t('dashboard.title')}>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Widget title={t('dashboard.revenueToday')} value={formatMoney(data.today.salesRevenue)} testId="dash-revenue-today">
          <Compare current={data.today.salesRevenue} previous={data.sameDayLastWeek.salesRevenue} />
          {new Big(data.today.returns).gt(0) && (
            <p className="text-xs text-muted-foreground" data-testid={DASH_RETURNS_TEST_ID}>
              {t('dashboard.returnsToday', { value: formatMoney(data.today.returns), net: formatMoney(data.today.netRevenue) })}
            </p>
          )}
        </Widget>
        <Widget title={t('dashboard.salesToday')} value={String(data.today.saleCount)}>
          <p className="text-xs text-muted-foreground">
            {t('dashboard.averageCheck', { value: data.today.averageCheck ? formatMoney(data.today.averageCheck) : tc('dash') })}
          </p>
        </Widget>
        <Widget title={t('dashboard.profitToday')} value={formatMoney(data.today.grossProfit)}>
          <Compare current={data.today.grossProfit} previous={data.sameDayLastWeek.grossProfit} />
        </Widget>
        <Widget title={t('dashboard.month')} value={formatMoney(data.monthToDate.salesRevenue)}>
          <MonthHint figures={data.monthToDate} />
        </Widget>
      </div>
      {data.monthDays.length > 0 && (
        <Card>
          <CardContent className="flex flex-col gap-1 pt-4">
            <h2 className="text-sm font-semibold">{t('dashboard.byDay')}</h2>
            <ul className="flex flex-col gap-1 text-xs">
              {data.monthDays.map((day) => {
                const width = max.gt(0) ? new Big(day.salesRevenue).div(max).times(100).toFixed(1) : '0'
                return (
                  <li key={day.date} className="grid grid-cols-[5.5rem_1fr_6.5rem] items-center gap-2">
                    <span className="tabular-nums">{formatBusinessDate(day.date)}</span>
                    <span className="h-2 rounded bg-primary/70" style={{ width: `${width}%` }} aria-hidden="true" />
                    <span className="text-right tabular-nums">{formatAmount(day.salesRevenue)}</span>
                  </li>
                )
              })}
            </ul>
          </CardContent>
        </Card>
      )}
      <p className="text-xs text-muted-foreground">{data.disclaimer}</p>
    </section>
  )
}

function Widget({ title, value, testId, children }: { title: string; value: string; testId?: string; children: ReactNode }) {
  return (
    <Card>
      <CardContent className="flex flex-col gap-1 pt-4">
        <p className="text-sm text-muted-foreground">{title}</p>
        <p className="text-2xl font-semibold tabular-nums" data-testid={testId}>
          {value}
        </p>
        {children}
      </CardContent>
    </Card>
  )
}

/** Изменение к тому же дню прошлой недели; без продаж неделю назад процент не считается. */
function Compare({ current, previous }: { current: string; previous: string }) {
  const { t } = useTranslation('reports')
  const before = new Big(previous)
  if (before.eq(0)) {
    return <p className="text-xs text-muted-foreground">{t('dashboard.lastWeek', { value: formatMoney(previous) })}</p>
  }
  const change = new Big(current).minus(before).div(before.abs()).times(100).round(0, Big.roundHalfUp)
  const sign = change.gt(0) ? '+' : change.lt(0) ? '−' : ''
  return (
    <p className={change.lt(0) ? 'text-xs text-destructive' : 'text-xs text-muted-foreground'}>
      {t('dashboard.vsLastWeek', { change: `${sign}${change.abs().toString()}`, value: formatMoney(previous) })}
    </p>
  )
}

function MonthHint({ figures }: { figures: DashboardFigures }) {
  const { t } = useTranslation('reports')
  return (
    <p className="text-xs text-muted-foreground">
      {t('dashboard.monthHint', { count: figures.saleCount, profit: formatMoney(figures.grossProfit) })}
    </p>
  )
}

/** OWNER: сумма под риском по себестоимости и число истёкших партий (FR-172, часть). */
function ExpiryRiskCard() {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: dashboardKeys.expiry,
    queryFn: () => call<RiskSummary>(api.GET('/api/v1/expiry/risk/summary')),
    staleTime: 0,
  })
  return (
    <Card data-testid={DASH_EXPIRY_TEST_ID}>
      <CardContent className="flex flex-col gap-1 pt-4">
        <p className="text-sm text-muted-foreground">{t('dashboard.atRisk')}</p>
        {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
        {query.isError && <p className="text-danger-fg">{problemText(problemOf(query.error))}</p>}
        {query.data && (
          <>
            <p className="text-2xl font-semibold tabular-nums">{formatMoney(query.data.atRiskValueAtCost)}</p>
            <p className="text-sm">{t('dashboard.expired', { count: query.data.expiredBatchCount })}</p>
          </>
        )}
        <Link className="text-sm text-primary underline-offset-4 hover:underline" to="/expiry">
          {t('dashboard.open')}
        </Link>
      </CardContent>
    </Card>
  )
}

/** Пополнение (FR-172, FR-174): рекомендации к заказу и ожидаемые поставки — без снимков, по запросу. */
function ReplenishmentCard() {
  const { t } = useTranslation('replenishment')
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: dashboardKeys.replenishment,
    queryFn: () => call<ReplenishmentSummary>(api.GET('/api/v1/replenishment/summary')),
    staleTime: 0,
  })
  return (
    <Card data-testid={DASH_REPLENISHMENT_TEST_ID}>
      <CardContent className="flex flex-col gap-1 pt-4">
        <p className="text-sm text-muted-foreground">{t('dashboard.title')}</p>
        {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
        {query.isError && <p className="text-danger-fg">{problemText(problemOf(query.error))}</p>}
        {query.data && (
          <>
            <p className="text-2xl font-semibold tabular-nums">{t('dashboard.count', { count: query.data.recommendations })}</p>
            <p className={query.data.urgent > 0 ? 'text-sm text-danger-fg' : 'text-sm'}>{t('dashboard.urgent', { count: query.data.urgent })}</p>
            <p className="text-sm">{t('dashboard.expectedToday', { count: query.data.expectedToday })}</p>
            <p className={query.data.overdueOrders > 0 ? 'text-sm text-danger-fg' : 'text-sm'}>
              {t('dashboard.overdue', { count: query.data.overdueOrders })}
            </p>
          </>
        )}
        <div className="flex flex-wrap gap-3">
          <Link className="text-sm text-primary underline-offset-4 hover:underline" to="/replenishment">
            {t('dashboard.open')}
          </Link>
          <Link className="text-sm text-primary underline-offset-4 hover:underline" to="/purchase-orders?tab=expected">
            {t('dashboard.openOrders')}
          </Link>
        </div>
      </CardContent>
    </Card>
  )
}

/** STAFF: истекающие партии без денег (FR-173, часть; FR-146). */
function StaffExpiryCard() {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: dashboardKeys.expiryStaff,
    queryFn: () => call<ExpiryLists>(api.GET('/api/v1/expiry/batches')),
    staleTime: 0,
  })
  const count = (group: string) => query.data?.groups.find((item) => item.group === group)?.batches.length ?? 0
  return (
    <Card data-testid={DASH_EXPIRY_TEST_ID}>
      <CardHeader>
        <h2 className="text-lg font-semibold">{t('dashboard.staffTitle')}</h2>
      </CardHeader>
      <CardContent className="flex flex-col gap-1">
        {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
        {query.isError && <p className="text-danger-fg">{problemText(problemOf(query.error))}</p>}
        {query.data && (
          <>
            <p>{t('dashboard.staffExpired', { count: count('EXPIRED') })}</p>
            <p>{t('dashboard.staffToday', { count: count('TODAY') })}</p>
            <p>{t('dashboard.staffSoon', { count: count('CRITICAL') })}</p>
          </>
        )}
        <Link className="text-sm text-primary underline-offset-4 hover:underline" to="/expiry">
          {t('dashboard.open')}
        </Link>
      </CardContent>
    </Card>
  )
}
