import { createContext } from 'react'
import type { LoginResponse, Me } from '@/shared/api/types'

export type AuthStatus = 'loading' | 'anonymous' | 'authenticated'

export interface AuthState {
  status: AuthStatus
  user: Me | null
  /** Сеанс закончился сам (истёк или отозван), а не по кнопке «Выйти» — показать пояснение на входе. */
  sessionExpired: boolean
  acceptSession: (response: LoginResponse) => void
  updateUser: (user: Me) => void
  logout: (everywhere?: boolean) => Promise<void>
}

export const AuthContext = createContext<AuthState | null>(null)
