import { queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import type {
  ExpiryActionDone,
  ExpiryActionRequest,
  ExpiryActions,
  ExpiryLists,
  RecalculateResult,
  RiskLevel,
  RiskResponse,
  RiskSummary,
  SavedReport,
  WriteOffView,
} from '@/shared/api/types'

/**
 * Сроки годности и риск (API.md §5.9). Риск считается сервером при каждом запросе по текущим данным
 * (D-062), поэтому кэш не держим: staleTime 0.
 */
export const expiryKeys = {
  all: ['expiry'] as const,
  lists: ['expiry', 'batches'] as const,
  risk: (level: RiskLevel | null) => ['expiry', 'risk', level] as const,
  summary: ['expiry', 'summary'] as const,
  actions: ['expiry', 'actions'] as const,
  saved: (from: string, to: string) => ['expiry', 'saved', from, to] as const,
}

export function expiryListsQuery() {
  return queryOptions({
    queryKey: expiryKeys.lists,
    queryFn: () => call<ExpiryLists>(api.GET('/api/v1/expiry/batches')),
    staleTime: 0,
  })
}

export function riskQuery(level: RiskLevel | null) {
  return queryOptions({
    queryKey: expiryKeys.risk(level),
    queryFn: () => call<RiskResponse>(api.GET('/api/v1/expiry/risk', { params: { query: level ? { level } : {} } })),
    staleTime: 0,
  })
}

export function riskSummaryQuery() {
  return queryOptions({
    queryKey: expiryKeys.summary,
    queryFn: () => call<RiskSummary>(api.GET('/api/v1/expiry/risk/summary')),
    staleTime: 0,
  })
}

export function actionsQuery() {
  return queryOptions({
    queryKey: expiryKeys.actions,
    queryFn: () => call<ExpiryActions>(api.GET('/api/v1/expiry/actions')),
    staleTime: 0,
  })
}

export function savedQuery(from: string, to: string) {
  return queryOptions({
    queryKey: expiryKeys.saved(from, to),
    queryFn: () => call<SavedReport>(api.GET('/api/v1/expiry/saved', { params: { query: { from, to } } })),
    staleTime: 0,
  })
}

export function markAction(body: ExpiryActionRequest): Promise<ExpiryActionDone> {
  return call<ExpiryActionDone>(api.POST('/api/v1/expiry/actions', { body }))
}

export function recalculate(): Promise<RecalculateResult> {
  return call<RecalculateResult>(api.POST('/api/v1/expiry/recalculate'))
}

export function setMarkdown(batchId: number, price: string): Promise<unknown> {
  return call(api.PUT('/api/v1/batches/{id}/markdown', { params: { path: { id: batchId } }, body: { price } }))
}

/** Списание всей партии готовым документом списания (Sprint 4); ключ идемпотентности — от вызывающего. */
export function writeOffBatch(batchId: number, quantity: string, reason: 'EXPIRED' | 'SPOILED' | 'RETURN_TO_SUPPLIER', key: string): Promise<WriteOffView> {
  return call<WriteOffView>(
    api.POST('/api/v1/write-offs', {
      params: { header: { 'Idempotency-Key': key } },
      body: { lines: [{ batchId, quantity, reason }] },
    }),
  )
}
