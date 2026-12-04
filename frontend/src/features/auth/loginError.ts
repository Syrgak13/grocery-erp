import { problemText, type Problem } from '@/shared/api/problem'
import { formatTime } from '@/shared/lib/dates'

/** Текст ошибки входа (P01): время блокировки — по часам магазина, 5xx — без технических деталей. */
export function loginErrorText(problem: Problem, t: (key: 'login.failed') => string): string {
  if (problem.code === 'AUTH_LOCKED' && typeof problem.params?.lockedUntil === 'string') {
    return problemText({ ...problem, params: { time: formatTime(problem.params.lockedUntil) } })
  }
  if (problem.status >= 500) {
    return t('login.failed')
  }
  return problemText(problem)
}
