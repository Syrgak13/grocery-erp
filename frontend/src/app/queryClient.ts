import { QueryClient } from '@tanstack/react-query'

/** Серверное состояние — только TanStack Query (ARCHITECTURE §6.1). */
export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 30_000,
        retry: 1,
        refetchOnWindowFocus: false,
      },
      mutations: {
        retry: false,
      },
    },
  })
}
