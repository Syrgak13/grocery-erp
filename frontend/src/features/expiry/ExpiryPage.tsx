import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerRiskBatch, type ExpiryGroup, type ExpiryThresholds, type RiskBatch, type RiskLevel } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
import { cn } from '@/shared/lib/cn'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatMoney } from '@/shared/lib/money'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent, CardHeader } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { ActionCenter } from './ActionCenter'
import { expiryKeys, expiryListsQuery, recalculate, riskQuery } from './expiryApi'
import { RISK_LEVELS, useQty } from './riskFormat'
import { BatchFlags, ExplanationToggle, LevelBadge } from './RiskParts'
import { SavedTab } from './SavedTab'

type Tab = 'lists' | 'risk' | 'actions' | 'saved'

export const EXPIRY_GROUP_FILTER_TEST_ID = 'expiry-group-filter'

/** Раздел «Сроки» (FR-141..146, FR-181..187): списки, риск, центр действий, «сохранено». */
export function ExpiryPage() {
  const { t } = useTranslation('expiry')
  const { isOwner } = useAccess()
  const [tab, setTab] = useState<Tab>('lists')
  const tabs: Tab[] = isOwner ? ['lists', 'risk', 'actions', 'saved'] : ['lists', 'risk', 'actions']
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('title')} description={t('description')} actions={isOwner ? <RecalculateButton /> : undefined} />
      <div role="tablist" aria-label={t('title')} className="flex flex-wrap gap-1 border-b">
        {tabs.map((name) => (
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
      {tab === 'lists' && <ListsTab />}
      {tab === 'risk' && <RiskTab />}
      {tab === 'actions' && <ActionCenter />}
      {tab === 'saved' && isOwner && <SavedTab />}
    </div>
  )
}

/** «Пересчитать» (FR-187): записывает события риска; сервер разрешает раз в минуту. */
function RecalculateButton() {
  const { t } = useTranslation('expiry')
  const queryClient = useQueryClient()
  const run = useMutation({
    mutationFn: recalculate,
    onSuccess: (result) => {
      toast.success(t('recalculated', { count: result.newEvents }))
      void queryClient.invalidateQueries({ queryKey: expiryKeys.all })
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })
  return (
    <Button variant="outline" disabled={run.isPending} onClick={() => run.mutate()}>
      {t('recalculate')}
    </Button>
  )
}

export function ThresholdsLine({ today, thresholds }: { today: string; thresholds: ExpiryThresholds }) {
  const { t } = useTranslation('expiry')
  return (
    <p className="text-sm text-muted-foreground">
      {t('today', { date: formatBusinessDate(today), t1: thresholds.t1Days, t2: thresholds.t2Days, t3: thresholds.t3Days, window: thresholds.windowDays })}
    </p>
  )
}

function groupDays(group: ExpiryGroup, thresholds: ExpiryThresholds): number {
  return group === 'CRITICAL' ? thresholds.t1Days : group === 'HIGH' ? thresholds.t2Days : thresholds.t3Days
}

const GROUPS: readonly ExpiryGroup[] = ['EXPIRED', 'TODAY', 'CRITICAL', 'HIGH', 'MEDIUM']

/**
 * Списки сроков (FR-141, AC-EXP-01/02): группы по дням до срока и порогам магазина. `?group=EXPIRED` —
 * только одна группа: так виджеты панели открывают список с нужным фильтром (AC-DASH-04).
 */
function ListsTab() {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const [params, setParams] = useSearchParams()
  const raw = params.get('group')
  const only = GROUPS.find((group) => group === raw) ?? null
  const query = useQuery(expiryListsQuery())
  if (query.isPending) return <p className="text-muted-foreground">{tc('loading')}</p>
  if (query.isError) return <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>
  const data = query.data
  const groups = data.groups.filter((group) => group.batches.length > 0 && (only === null || group.group === only))
  return (
    <div className="flex flex-col gap-4">
      <ThresholdsLine today={data.today} thresholds={data.thresholds} />
      {only && (
        <div className="flex flex-wrap items-center gap-2" data-testid={EXPIRY_GROUP_FILTER_TEST_ID}>
          <span className="text-sm">{t('filteredBy', { group: t(`groups.${only}`, { days: groupDays(only, data.thresholds) }) })}</span>
          <Button size="sm" variant="outline" onClick={() => setParams({}, { replace: true })}>
            {t('showAllGroups')}
          </Button>
        </div>
      )}
      {groups.length === 0 && <p className="text-muted-foreground">{t('empty')}</p>}
      {groups.map((group) => (
        <Card key={group.group} data-group={group.group}>
          <CardHeader>
            <h2 className="text-lg font-semibold">
              {t(`groups.${group.group}`, { days: groupDays(group.group, data.thresholds) })} · {group.batches.length}
            </h2>
          </CardHeader>
          <CardContent>
            <BatchTable batches={group.batches} />
          </CardContent>
        </Card>
      ))}
    </div>
  )
}

/** Риск партий (FR-182..185): прогноз по FEFO, количество под риском, уровень и объяснение. */
function RiskTab() {
  const { t } = useTranslation('expiry')
  const { t: tc } = useTranslation()
  const [level, setLevel] = useState<RiskLevel | null>(null)
  const query = useQuery(riskQuery(level))
  return (
    <div className="flex flex-col gap-4">
      <div role="group" aria-label={t('levelFilter')} className="flex flex-wrap gap-2">
        {[null, ...RISK_LEVELS].map((value) => (
          <Button key={value ?? 'all'} size="sm" variant={level === value ? 'default' : 'outline'} aria-pressed={level === value} onClick={() => setLevel(value)}>
            {value ? t(`levels.${value}`) : t('allLevels')}
          </Button>
        ))}
      </div>
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {query.data && (
        <>
          <ThresholdsLine today={query.data.today} thresholds={query.data.thresholds} />
          {query.data.batches.length === 0 ? (
            <p className="text-muted-foreground">{t('emptyRisk')}</p>
          ) : (
            <Card>
              <CardContent className="pt-4">
                <BatchTable batches={query.data.batches} withForecast />
              </CardContent>
            </Card>
          )}
        </>
      )}
    </div>
  )
}

function BatchTable({ batches, withForecast = false }: { batches: RiskBatch[]; withForecast?: boolean }) {
  const { t } = useTranslation('expiry')
  const qty = useQty()
  const owner = batches.some(isOwnerRiskBatch)
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t('columns.product')}</TableHead>
          <TableHead>{t('columns.expiry')}</TableHead>
          <TableHead className="text-right">{t('columns.daysLeft')}</TableHead>
          <TableHead className="text-right">{t('columns.qty')}</TableHead>
          {withForecast && <TableHead className="text-right">{t('columns.expectedSold')}</TableHead>}
          <TableHead className="text-right">{t('columns.riskQty')}</TableHead>
          <TableHead>{t('columns.level')}</TableHead>
          {owner && <TableHead className="text-right">{t('columns.valueAtCost')}</TableHead>}
          <TableHead>{t('columns.explain')}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {batches.map((batch) => (
          <TableRow key={batch.batchId} data-batch={batch.batchId}>
            <TableCell>
              <div className="flex flex-col gap-1">
                <span className="font-medium">{batch.product.name}</span>
                <span className="flex flex-wrap items-center gap-1 text-xs text-muted-foreground">
                  {t('batchNumber', { number: batch.batchNumber })}
                  <BatchFlags batch={batch} />
                </span>
              </div>
            </TableCell>
            <TableCell className="tabular-nums">{formatBusinessDate(batch.expiryDate)}</TableCell>
            <TableCell className="text-right tabular-nums">{batch.daysLeft}</TableCell>
            <TableCell className="text-right tabular-nums">{qty(batch.qtyOnHand, batch.product.unit)}</TableCell>
            {withForecast && <TableCell className="text-right tabular-nums">{qty(batch.expectedSold, batch.product.unit)}</TableCell>}
            <TableCell className="text-right tabular-nums">{qty(batch.riskQty, batch.product.unit)}</TableCell>
            <TableCell>
              <LevelBadge level={batch.level} />
            </TableCell>
            {owner && <TableCell className="text-right tabular-nums">{isOwnerRiskBatch(batch) ? formatMoney(batch.valueAtCost) : ''}</TableCell>}
            <TableCell className="min-w-48 max-w-md">
              <ExplanationToggle batch={batch} />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  )
}
