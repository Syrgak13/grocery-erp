/**
 * Даты и время в часовом поясе магазина Asia/Bishkek (LOCALIZATION_GUIDE §6).
 * Моменты из API — UTC ISO 8601; бизнес-даты и сроки годности — строки YYYY-MM-DD без часового пояса.
 */
export const BUSINESS_TIME_ZONE = 'Asia/Bishkek'

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/

/** «2026-11-26» → «26.11.2026». Срок годности не проходит через Date, чтобы не сдвинуться на сутки. */
export function formatBusinessDate(isoDate: string): string {
  const match = ISO_DATE.exec(isoDate)
  if (!match) {
    throw new Error(`Invalid business date: ${isoDate}`)
  }
  const [, year, month, day] = match
  return `${day}.${month}.${year}`
}

const dateTimeParts = new Intl.DateTimeFormat('ru-KG', {
  timeZone: BUSINESS_TIME_ZONE,
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** «2026-11-26T17:30:00Z» → «26.11.2026 23:30» (без запятой, LOC-009). */
export function formatInstant(isoInstant: string): string {
  const parts = Object.fromEntries(
    dateTimeParts.formatToParts(new Date(isoInstant)).map((part) => [part.type, part.value]),
  )
  return `${parts.day}.${parts.month}.${parts.year} ${parts.hour}:${parts.minute}`
}

const timeParts = new Intl.DateTimeFormat('ru-KG', {
  timeZone: BUSINESS_TIME_ZONE,
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})

/** «2026-11-26T17:30:00Z» → «23:30» по времени магазина (например, до какого времени заблокирован вход). */
export function formatTime(isoInstant: string): string {
  const parts = Object.fromEntries(timeParts.formatToParts(new Date(isoInstant)).map((part) => [part.type, part.value]))
  return `${parts.hour}:${parts.minute}`
}

const isoDateFormat = new Intl.DateTimeFormat('en-CA', {
  timeZone: BUSINESS_TIME_ZONE,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
})

/** Сегодня по Бишкеку в виде «2026-11-26» — для полей даты по умолчанию; «сегодня» для учёта задаёт сервер. */
export function todayBusinessDate(now: Date = new Date()): string {
  return isoDateFormat.format(now)
}
