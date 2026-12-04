/**
 * Access-токен живёт только в памяти вкладки (SECURITY §2.3, ARCHITECTURE §6.4): не в localStorage,
 * поэтому XSS не может унести его из хранилища. После перезагрузки страницы токен получается
 * тихим refresh по httpOnly-cookie, которую JavaScript не видит.
 */
let accessToken: string | null = null

type Listener = () => void
const sessionEndedListeners = new Set<Listener>()

export function getAccessToken(): string | null {
  return accessToken
}

export function setAccessToken(token: string | null): void {
  accessToken = token
}

/** Сеанс закончился (refresh не удался): интерфейс показывает вход и возвращает пользователя назад. */
export function onSessionEnded(listener: Listener): () => void {
  sessionEndedListeners.add(listener)
  return () => sessionEndedListeners.delete(listener)
}

export function notifySessionEnded(): void {
  accessToken = null
  sessionEndedListeners.forEach((listener) => listener())
}
