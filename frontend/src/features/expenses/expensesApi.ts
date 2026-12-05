import { keepPreviousData, queryOptions } from '@tanstack/react-query'
import { api } from '@/shared/api/client'
import { call } from '@/shared/api/call'
import type { ExpenseCategoryView, ExpenseListResponse, RecurringExpenseView } from '@/shared/api/types'

export const expenseKeys = {
  all: ['expenses'] as const,
  list: (filters: ExpenseFilters, page: number) => ['expenses', 'list', filters, page] as const,
  categories: ['expenses', 'categories'] as const,
  recurring: ['expenses', 'recurring'] as const,
}

export const PAGE_SIZE = 20

export interface ExpenseFilters {
  from?: string | undefined
  to?: string | undefined
  categoryId?: number | undefined
}

export function expensesQuery(filters: ExpenseFilters, page: number) {
  return queryOptions({
    queryKey: expenseKeys.list(filters, page),
    queryFn: () => {
      const query = Object.fromEntries(Object.entries(filters).filter(([, value]) => value !== undefined))
      return call<ExpenseListResponse>(api.GET('/api/v1/expenses', { params: { query: { ...query, page, size: PAGE_SIZE } } }))
    },
    placeholderData: keepPreviousData,
  })
}

export function expenseCategoriesQuery() {
  return queryOptions({
    queryKey: expenseKeys.categories,
    queryFn: () => call<ExpenseCategoryView[]>(api.GET('/api/v1/expense-categories')),
    staleTime: 60_000,
  })
}

export function recurringExpensesQuery() {
  return queryOptions({
    queryKey: expenseKeys.recurring,
    queryFn: () => call<RecurringExpenseView[]>(api.GET('/api/v1/recurring-expenses')),
  })
}
