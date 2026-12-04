import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api } from '@/shared/api/client'
import { refreshSession } from '@/shared/api/refresh'
import type { LoginResponse, Me } from '@/shared/api/types'
import { AuthContext, type AuthState, type AuthStatus } from './authContext'
import { onSessionEnded, setAccessToken } from './tokenStore'

/**
 * Состояние входа (ARCHITECTURE §6.4). При открытии приложения — тихий refresh по cookie:
 * если сеанс жив, пользователь сразу видит свой экран, без повторного ввода пароля.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [status, setStatus] = useState<AuthStatus>('loading')
  const [user, setUser] = useState<Me | null>(null)
  const [sessionExpired, setSessionExpired] = useState(false)

  const acceptSession = useCallback((response: LoginResponse) => {
    setAccessToken(response.accessToken)
    setUser(response.user)
    setStatus('authenticated')
    setSessionExpired(false)
  }, [])

  useEffect(() => {
    let cancelled = false
    void refreshSession()
      .catch(() => null)
      .then((response) => {
        if (cancelled) return
        if (response) {
          acceptSession(response)
        } else {
          setStatus('anonymous')
        }
      })
    return () => {
      cancelled = true
    }
  }, [acceptSession])

  useEffect(
    () =>
      onSessionEnded(() => {
        setUser(null)
        setStatus('anonymous')
        setSessionExpired(true)
        queryClient.clear()
      }),
    [queryClient],
  )

  const logout = useCallback(
    async (everywhere = false) => {
      try {
        await api.POST(everywhere ? '/api/v1/auth/logout-all' : '/api/v1/auth/logout')
      } catch {
        // Нет сети: локально всё равно выходим; refresh-cookie истечёт сама (SECURITY §2.5)
      } finally {
        setAccessToken(null)
        setUser(null)
        setStatus('anonymous')
        setSessionExpired(false)
        queryClient.clear()
      }
    },
    [queryClient],
  )

  const value = useMemo<AuthState>(
    () => ({ status, user, sessionExpired, acceptSession, updateUser: setUser, logout }),
    [status, user, sessionExpired, acceptSession, logout],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
