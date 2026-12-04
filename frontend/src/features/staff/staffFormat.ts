import { formatInstant } from '@/shared/lib/dates'

/** «26.11.2026 08:15» или «—», если сотрудник ещё не входил (AC-STORE-09). */
export function formatLastLogin(value: string | null, dash: string): string {
  return value ? formatInstant(value) : dash
}
