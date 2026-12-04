/**
 * Куда вернуть после входа (`?next=`). Только путь внутри приложения: `//evil.example` или
 * `https://…` отбрасываются, иначе ссылка на вход стала бы открытым редиректом (SECURITY §5).
 */
export function safeNext(next: string | null): string | null {
  if (!next || !next.startsWith('/') || next.startsWith('//') || next.startsWith('/\\')) {
    return null
  }
  if (next.startsWith('/login') || next.startsWith('/register')) {
    return null
  }
  return next
}
