import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { ReconciliationIssue, ReconciliationView, StockValueView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { formatInstant } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { toast } from '@/shared/ui/toast'

const dashboardKeys = {
  value: ['dashboard', 'stock-value'] as const,
  reconciliation: ['dashboard', 'reconciliation'] as const,
}

/**
 * Панель. OWNER: стоимость склада по средней (FR-076) и баннер ночной сверки (FR-075).
 * Остальные показатели (продажи, сроки, пополнение) появятся в своих спринтах — без выдуманных цифр (D-044).
 */
export function DashboardPage() {
  const { t } = useTranslation()
  const { isOwner } = useAccess()
  if (!isOwner) {
    return <PageHeader title={t('placeholder.todayTitle')} description={t('placeholder.todayDescription')} />
  }
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('placeholder.dashboardTitle')} description={t('placeholder.dashboardDescription')} />
      <ReconciliationBanner />
      <div className="grid gap-4 md:grid-cols-2">
        <StockValueCard />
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
