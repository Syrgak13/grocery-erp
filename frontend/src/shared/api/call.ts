import { isProblem, type Problem } from './problem'

/** Ошибка вызова API с телом RFC 9457 (API.md §3). Сеть недоступна — код `NETWORK`, статус 0. */
export class ApiError extends Error {
  readonly problem: Problem

  constructor(problem: Problem) {
    super(problem.code)
    this.name = 'ApiError'
    this.problem = problem
  }
}

interface FetchResult<T> {
  data?: T
  error?: unknown
  response: Response
}

/**
 * Превращает ответ openapi-fetch в данные или `ApiError` — так TanStack Query и формы
 * обрабатывают ошибки одинаково. `T` — точный тип ответа из `types.ts`.
 */
export async function call<T>(request: Promise<FetchResult<unknown>>): Promise<T> {
  let result: FetchResult<unknown>
  try {
    result = await request
  } catch {
    throw new ApiError({ status: 0, code: 'NETWORK' })
  }
  if (result.response.ok) {
    return result.data as T
  }
  const body = result.error
  throw new ApiError(isProblem(body) ? body : { status: result.response.status, code: 'UNKNOWN' })
}

export function problemOf(error: unknown): Problem {
  if (error instanceof ApiError) {
    return error.problem
  }
  return { status: 0, code: 'UNKNOWN' }
}
