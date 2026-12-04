import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { ApiError, call } from '@/shared/api/call'
import type {
  LossGrouping,
  MarginReportResponse,
  PnlResponse,
  SalesGrouping,
  SalesReportResponse,
  WriteOffReportResponse,
} from '@/shared/api/types'

export type ReportName = 'sales' | 'gross-profit' | 'pnl' | 'margin' | 'discounts' | 'write-offs'
export const REPORTS: readonly ReportName[] = ['sales', 'gross-profit', 'pnl', 'margin', 'discounts', 'write-offs']

export interface ReportParams {
  from?: string | undefined
  to?: string | undefined
  groupBy?: SalesGrouping | LossGrouping | undefined
}

function query(params: ReportParams) {
  return Object.fromEntries(Object.entries(params).filter(([, value]) => value !== undefined && value !== '')) as Record<string, string>
}

/** Отчёт всегда перечитывается при открытии: продажи и расходы меняются в других разделах. */
const options = { placeholderData: keepPreviousData, staleTime: 0 } as const

export function salesReportQuery(name: 'sales' | 'gross-profit' | 'discounts', params: ReportParams) {
  return queryOptions({
    queryKey: ['reports', name, params] as const,
    queryFn: () => {
      const q = { params: { query: query(params) } }
      return call<SalesReportResponse>(
        name === 'sales'
          ? api.GET('/api/v1/reports/sales', q)
          : name === 'gross-profit'
            ? api.GET('/api/v1/reports/gross-profit', q)
            : api.GET('/api/v1/reports/discounts', q),
      )
    },
    ...options,
  })
}

export function pnlQuery(params: ReportParams) {
  return queryOptions({
    queryKey: ['reports', 'pnl', params] as const,
    queryFn: () => call<PnlResponse>(api.GET('/api/v1/reports/pnl', { params: { query: query(params) } })),
    ...options,
  })
}

export function marginQuery(params: ReportParams) {
  return queryOptions({
    queryKey: ['reports', 'margin', params] as const,
    queryFn: () => call<MarginReportResponse>(api.GET('/api/v1/reports/margin', { params: { query: query(params) } })),
    ...options,
  })
}

export function writeOffReportQuery(params: ReportParams) {
  return queryOptions({
    queryKey: ['reports', 'write-offs', params] as const,
    queryFn: () => call<WriteOffReportResponse>(api.GET('/api/v1/reports/write-offs', { params: { query: query(params) } })),
    ...options,
  })
}

/** CSV тех же данных, что на экране (FR-155, AC-REP-07); имя файла задаёт сервер. */
export async function downloadReport(name: ReportName, params: ReportParams): Promise<void> {
  const { data, response } = await api.GET('/api/v1/reports/{name}/export', {
    params: { path: { name }, query: { ...query(params), format: 'csv' } },
    parseAs: 'blob',
  })
  if (!response.ok || !data) {
    throw new ApiError({ status: response.status, code: 'UNKNOWN' })
  }
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const fileName = /filename="([^"]+)"/.exec(disposition)?.[1] ?? `${name}.csv`
  const url = URL.createObjectURL(data as Blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.click()
  URL.revokeObjectURL(url)
}
