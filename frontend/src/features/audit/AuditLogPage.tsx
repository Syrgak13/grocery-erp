import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { ChevronDown, ChevronRight } from 'lucide-react'
import { Fragment, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { staffNamesQuery } from '@/shared/api/lookups'
import { problemText } from '@/shared/api/problem'
import type { AuditLogEntry, AuditLogPage as AuditPage } from '@/shared/api/types'
import { formatInstant } from '@/shared/lib/dates'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { AUDIT_EVENT_TYPES, isKnownEventType } from './auditEvents'

export const AUDIT_ROW_TEST_ID = 'audit-row'
export const AUDIT_DETAILS_TEST_ID = 'audit-details'

const PAGE_SIZE = 50
const selectClass = 'h-10 rounded-md border border-input bg-card px-3 text-sm'

interface Filters {
  from?: string | undefined
  to?: string | undefined
  userId?: number | undefined
  eventType?: string | undefined
}

/**
 * Журнал аудита (FR-212): только OWNER; фильтры по дням, сотруднику и типу события, новые сверху, «Показать ещё»
 * по курсору. Строка раскрывается: было и стало (план Sprint 10, вопрос 4).
 */
export function AuditLogPage() {
  const { t } = useTranslation('audit')
  const { t: tc } = useTranslation()
  const [filters, setFilters] = useState<Filters>({})
  const [open, setOpen] = useState<number | null>(null)
  const users = useQuery(staffNamesQuery())
  const query = useInfiniteQuery({
    queryKey: ['audit-log', filters] as const,
    initialPageParam: null as string | null,
    queryFn: ({ pageParam }) => {
      const params = Object.fromEntries(Object.entries(filters).filter(([, value]) => value !== undefined))
      return call<AuditPage>(
        api.GET('/api/v1/audit-log', { params: { query: { ...params, size: PAGE_SIZE, ...(pageParam ? { cursor: pageParam } : {}) } } }),
      )
    },
    getNextPageParam: (last) => last.nextCursor ?? undefined,
    staleTime: 0,
  })
  const change = (patch: Filters) => {
    setFilters((current) => ({ ...current, ...patch }))
    setOpen(null)
  }
  const entries = query.data?.pages.flatMap((page) => page.items) ?? []
  const eventName = (type: string) => (isKnownEventType(type) ? t(`events.${type}`) : type)

  return (
    <div className="flex flex-col gap-4">
      <PageHeader title={t('title')} description={t('description')} />
      <div className="flex flex-wrap items-end gap-3">
        <FormField label={t('filters.from')}>
          <Input type="date" value={filters.from ?? ''} onChange={(event) => change({ from: event.target.value || undefined })} />
        </FormField>
        <FormField label={t('filters.to')}>
          <Input type="date" value={filters.to ?? ''} onChange={(event) => change({ to: event.target.value || undefined })} />
        </FormField>
        <FormField label={t('filters.user')}>
          <select
            className={selectClass}
            value={filters.userId ?? ''}
            onChange={(event) => change({ userId: event.target.value ? Number(event.target.value) : undefined })}
          >
            <option value="">{t('filters.anyUser')}</option>
            {(users.data?.items ?? []).map((user) => (
              <option key={user.id} value={user.id}>
                {user.fullName}
              </option>
            ))}
          </select>
        </FormField>
        <FormField label={t('filters.type')}>
          <select className={selectClass} value={filters.eventType ?? ''} onChange={(event) => change({ eventType: event.target.value || undefined })}>
            <option value="">{t('filters.anyType')}</option>
            {AUDIT_EVENT_TYPES.map((type) => (
              <option key={type} value={type}>
                {t(`events.${type}`)}
              </option>
            ))}
          </select>
        </FormField>
        <Button variant="outline" onClick={() => change({ from: undefined, to: undefined, userId: undefined, eventType: undefined })}>
          {t('filters.reset')}
        </Button>
      </div>
      {query.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {query.isError && <Alert variant="danger">{problemText(problemOf(query.error))}</Alert>}
      {query.data && entries.length === 0 && <Alert variant="info">{t('empty')}</Alert>}
      {entries.length > 0 && (
        <Card className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead className="w-8">
                  <span className="sr-only">{t('details')}</span>
                </TableHead>
                <TableHead>{t('columns.time')}</TableHead>
                <TableHead>{t('columns.user')}</TableHead>
                <TableHead>{t('columns.event')}</TableHead>
                <TableHead>{t('columns.object')}</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {entries.map((entry) => {
                const expanded = open === entry.id
                return (
                  <Fragment key={entry.id}>
                    <TableRow data-testid={AUDIT_ROW_TEST_ID}>
                      <TableCell>
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-expanded={expanded}
                          aria-label={expanded ? t('hide') : t('details')}
                          onClick={() => setOpen(expanded ? null : entry.id)}
                        >
                          {expanded ? <ChevronDown className="size-4" aria-hidden="true" /> : <ChevronRight className="size-4" aria-hidden="true" />}
                        </Button>
                      </TableCell>
                      <TableCell className="whitespace-nowrap tabular-nums">{formatInstant(entry.createdAt)}</TableCell>
                      <TableCell>{entry.userName ?? (entry.userId === null ? t('system') : `#${entry.userId}`)}</TableCell>
                      <TableCell>{eventName(entry.eventType)}</TableCell>
                      <TableCell>{objectText(entry, t)}</TableCell>
                    </TableRow>
                    {expanded && (
                      <TableRow>
                        <TableCell colSpan={5} className="bg-muted/40">
                          <Details entry={entry} />
                        </TableCell>
                      </TableRow>
                    )}
                  </Fragment>
                )
              })}
            </TableBody>
          </Table>
        </Card>
      )}
      {query.hasNextPage && (
        <Button variant="outline" className="self-center" disabled={query.isFetchingNextPage} onClick={() => void query.fetchNextPage()}>
          {query.isFetchingNextPage ? tc('loading') : t('more')}
        </Button>
      )}
    </div>
  )
}

type AuditT = ReturnType<typeof useTranslation<'audit'>>['t']

function objectText(entry: AuditLogEntry, t: AuditT): string {
  if (entry.entityType === null) return ''
  const name = t(`entities.${entry.entityType}`, { defaultValue: entry.entityType })
  return entry.entityId === null ? name : t('object', { type: name, id: entry.entityId })
}

/** Было и стало: ключи — как в журнале (названия полей), значения — как записаны. */
function Details({ entry }: { entry: AuditLogEntry }) {
  const { t } = useTranslation('audit')
  if (entry.oldValue === null && entry.newValue === null) {
    return <p className="text-sm text-muted-foreground">{t('noValues')}</p>
  }
  return (
    <div className="grid gap-3 sm:grid-cols-2" data-testid={AUDIT_DETAILS_TEST_ID}>
      <Values title={t('before')} values={entry.oldValue} />
      <Values title={t('after')} values={entry.newValue} />
    </div>
  )
}

function Values({ title, values }: { title: string; values: Record<string, unknown> | null }) {
  const { t: tc } = useTranslation()
  return (
    <div className="min-w-0">
      <p className="text-sm font-semibold">{title}</p>
      {values === null || Object.keys(values).length === 0 ? (
        <p className="text-sm text-muted-foreground">{tc('dash')}</p>
      ) : (
        <dl className="grid grid-cols-[minmax(0,auto)_minmax(0,1fr)] gap-x-3 gap-y-1 text-sm">
          {Object.entries(values).map(([key, value]) => (
            <Fragment key={key}>
              <dt className="font-mono text-muted-foreground">{key}</dt>
              <dd className="break-words">{show(value)}</dd>
            </Fragment>
          ))}
        </dl>
      )}
    </div>
  )
}

function show(value: unknown): string {
  if (value === null || value === undefined) return '—'
  if (typeof value === 'string') return value
  if (typeof value === 'number' || typeof value === 'boolean') return String(value)
  return JSON.stringify(value)
}
