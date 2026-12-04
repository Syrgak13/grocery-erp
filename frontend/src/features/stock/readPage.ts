/** Номер страницы из строки запроса: некорректное значение — первая страница. */
export function readPage(value: string | null): number {
  const page = Number(value)
  return Number.isSafeInteger(page) && page > 0 ? page : 0
}
