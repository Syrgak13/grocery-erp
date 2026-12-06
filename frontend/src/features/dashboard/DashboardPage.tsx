import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { DashboardFigures, ExpiryGroup, ReplenishmentSummary, RiskSummary, OwnerDashboardResponse, ReconciliationIssue, ReconciliationView, StaffDashboardResponse, StockValueView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatBusinessDate, formatInstant } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { toast } from '@/shared/ui/toast'

export const DASH_RETURNS_TEST_ID = 'dash-returns-today'
export const DASH_EXPIRY_TEST_ID = 'dash-expiry'
export const DASH_REPLENISHMENT_TEST_ID = 'dash-replenishment'

export const DASH_STAFF_TEST_ID = 'dash-staff'
export const DASH_OWN_REVENUE_TEST_ID = 'dash-own-revenue'
export const DASH_LOW_STOCK_TEST_ID = 'dash-low-stock'
export const DASH_EXPIRY_LINK_TEST_ID = 'dash-expiry-link'

const dashboardKeys = {
  value: ['dashboard', 'stock-value'] as const,
  owner: ['dashboard', 'owner'] as const,
  reconciliation: ['dashboard', 'reconciliation'] as const,
  expiry: ['expiry', 'dashboard'] as const,
  staff: ['dashboard', 'staff'] as const,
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
        <StaffDashboard />
      </div>
    )
  }
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('placeholder.dashboardTitle')} description={t('placeholder.dashboardDescription')} actions={<NewPurchaseButton />} />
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

/** Лаймовая кнопка быстрого действия в шапке панели, как «Новый приход» в макете (D-066). */
function NewPurchaseButton() {
  const { t } = useTranslation('purchases')
  return (
    <Button asChild variant="accent">
      <Link to="/purchases/new">{t('list.add')}</Link>
    </Button>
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
            <p className="text-sm text-muted-foreground">{t('dashboard.stockValueHint', { count: query.data.productCount })}</p>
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
  const best = max.gt(0) ? data.monthDays.find((day) => new Big(day.salesRevenue).eq(max)) : undefined
  return (
    <section className="flex flex-col gap-3" aria-label={t('dashboard.title')}>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Widget title={t('dashboard.revenueToday')} value={formatMoney(data.today.salesRevenue)} testId="dash-revenue-today" highlight>
          <Compare current={data.today.salesRevenue} previous={data.sameDayLastWeek.salesRevenue} />
          {new Big(data.today.returns).gt(0) && (
            <p className="text-sm text-muted-foreground" data-testid={DASH_RETURNS_TEST_ID}>
              {t('dashboard.returnsToday', { value: formatMoney(data.today.returns), net: formatMoney(data.today.netRevenue) })}
            </p>
          )}
        </Widget>
        <Widget title={t('dashboard.salesToday')} value={String(data.today.saleCount)}>
          <p className="text-sm text-muted-foreground">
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
          <CardContent className="flex flex-col gap-4 pt-5">
            <div className="flex flex-wrap items-baseline justify-between gap-2">
              <h2 className="text-base font-bold">{t('dashboard.byDay')}</h2>
              {best && (
                <p className="text-sm text-muted-foreground">
                  {t('dashboard.bestDay', { date: formatBusinessDate(best.date), value: formatAmount(best.salesRevenue) })}
                </p>
              )}
            </div>
            {/* Столбцы по дням; самый выручный день — насыщенным цветом. Сумма и дата — для экранного диктора. */}
            <ul className="flex h-48 justify-around gap-1 sm:gap-1.5">
              {data.monthDays.map((day) => {
                const revenue = new Big(day.salesRevenue)
                const height = max.gt(0) ? revenue.div(max).times(100).toFixed(1) : '0'
                const top = max.gt(0) && revenue.eq(max)
                return (
                  <li key={day.date} className="flex min-w-0 max-w-16 flex-1 flex-col items-center gap-1.5">
                    <span className="flex w-full flex-1 items-end" aria-hidden="true">
                      <span className={top ? 'w-full rounded-t-lg bg-primary' : 'w-full rounded-t-lg bg-primary/15'} style={{ height: `${height}%` }} />
                    </span>
                    <span className="text-[11px] leading-none text-muted-foreground tabular-nums" aria-hidden="true">
                      {Number(day.date.slice(8, 10))}
                    </span>
                    <span className="sr-only">
                      {formatBusinessDate(day.date)} {formatAmount(day.salesRevenue)}
                    </span>
                  </li>
                )
              })}
            </ul>
          </CardContent>
        </Card>
      )}
      <p className="text-sm text-muted-foreground">{data.disclaimer}</p>
    </section>
  )
}

function Widget({ title, value, testId, highlight, children }: { title: string; value: string; testId?: string; highlight?: boolean; children: ReactNode }) {
  // Акцентная карточка: основной цвет, весь текст белый (контраст 5,39:1)
  return (
    <Card className={highlight ? 'border-primary bg-primary text-primary-foreground [&_p]:text-primary-foreground' : undefined}>
      <CardContent className="flex flex-col gap-1 pt-5">
        <p className="text-sm font-medium text-muted-foreground">{title}</p>
        <p className="text-3xl font-extrabold tracking-tight tabular-nums" data-testid={testId}>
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
    return <p className="text-sm text-muted-foreground">{t('dashboard.lastWeek', { value: formatMoney(previous) })}</p>
  }
  const change = new Big(current).minus(before).div(before.abs()).times(100).round(0, Big.roundHalfUp)
  const sign = change.gt(0) ? '+' : change.lt(0) ? '−' : ''
  return (
    <p className={change.lt(0) ? 'text-sm text-destructive' : 'text-sm text-muted-foreground'}>
      {t('dashboard.vsLastWeek', { change: `${sign}${change.abs().toString()}`, value: formatMoney(previous) })}
    </p>
  )
}

function MonthHint({ figures }: { figures: DashboardFigures }) {
  const { t } = useTranslation('reports')
  return (
    <p className="text-sm text-muted-foreground">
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
            <ExpiryLink group="EXPIRED" label={t('dashboard.expired', { count: query.data.expiredBatchCount })} danger={query.data.expiredBatchCount > 0} />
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
            <Link
              className={query.data.urgent > 0 ? 'text-sm text-danger-fg underline-offset-4 hover:underline' : 'text-sm underline-offset-4 hover:underline'}
              to="/replenishment?urgent=1"
            >
              {t('dashboard.urgent', { count: query.data.urgent })}
            </Link>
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

/**
 * Панель STAFF (FR-173, AC-DASH-03): сроки и малый остаток — только количества, деньги — лишь сумма своих чеков
 * за сегодня. Данные с отдельного маршрута без денег магазина (правило 7).
 */
function StaffDashboard() {
  const { t } = useTranslation('reports')
  const { t: tc } = useTranslation()
  const query = useQuery({
    queryKey: dashboardKeys.staff,
    queryFn: () => call<StaffDashboardResponse>(api.GET('/api/v1/dashboard/staff')),
    staleTime: 0,
  })
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  const data = query.data
  return (
    <div className="grid gap-4 md:grid-cols-2" data-testid={DASH_STAFF_TEST_ID}>
      <Widget title={t('staff.mySales')} value={formatMoney(data.ownRevenue)} testId={DASH_OWN_REVENUE_TEST_ID}>
        <p className="text-sm text-muted-foreground">{t('staff.myReceipts', { count: data.ownSaleCount })}</p>
        <Link className="text-sm text-primary underline-offset-4 hover:underline" to="/sales">
          {t('staff.openSales')}
        </Link>
      </Widget>
      <Card data-testid={DASH_EXPIRY_TEST_ID}>
        <CardContent className="flex flex-col gap-1 pt-4">
          <p className="text-sm text-muted-foreground">{t('staff.expiryTitle')}</p>
          <ExpiryLink group="EXPIRED" label={t('staff.expired', { count: data.expiry.expired })} danger={data.expiry.expired > 0} />
          <ExpiryLink group="TODAY" label={t('staff.today', { count: data.expiry.today })} danger={data.expiry.today > 0} />
          <ExpiryLink group="CRITICAL" label={t('staff.critical', { count: data.expiry.critical })} />
          <ExpiryLink group="HIGH" label={t('staff.high', { count: data.expiry.high })} />
        </CardContent>
      </Card>
      <Card className="md:col-span-2" data-testid={DASH_LOW_STOCK_TEST_ID}>
        <CardContent className="flex flex-col gap-2 pt-4">
          <p className="text-sm text-muted-foreground">{t('staff.lowStockTitle', { count: data.lowStockTotal })}</p>
          {data.lowStock.length === 0 ? (
            <p className="text-sm">{t('staff.lowStockNone')}</p>
          ) : (
            <ul className="flex flex-col divide-y text-sm">
              {data.lowStock.map((item) => (
                <li key={item.productId} className="flex items-center justify-between gap-2 py-1">
                  <Link className="min-w-0 truncate text-primary underline-offset-4 hover:underline" to={`/catalog/products/${item.productId}`}>
                    {item.name}
                  </Link>
                  <span className={item.urgent ? 'shrink-0 tabular-nums text-danger-fg' : 'shrink-0 tabular-nums'}>
                    {formatQuantityNumber(item.stock, item.unit)} {tc(`units.${item.unit}`)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
    </div>
  )
}

/** Строка виджета сроков ведёт в список с фильтром группы (AC-DASH-04). */
function ExpiryLink({ group, label, danger = false }: { group: ExpiryGroup; label: string; danger?: boolean }) {
  return (
    <Link
      className={danger ? 'text-sm text-danger-fg underline-offset-4 hover:underline' : 'text-sm underline-offset-4 hover:underline'}
      to={`/expiry?group=${group}`}
      data-testid={`${DASH_EXPIRY_LINK_TEST_ID}-${group}`}
    >
      {label}
    </Link>
  )
}
