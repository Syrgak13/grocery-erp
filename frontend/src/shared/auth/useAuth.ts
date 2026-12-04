import { useContext } from 'react'
import type { PermissionCode, Role } from '@/shared/api/types'
import { AuthContext, type AuthState } from './authContext'

export function useAuth(): AuthState {
  const context = useContext(AuthContext)
  if (!context) {
    throw new Error('useAuth must be used inside <AuthProvider>')
  }
  return context
}

/** Права для показа разделов (FR-010). Это не защита: сервер проверяет каждый запрос сам. */
export function useAccess() {
  const { user } = useAuth()
  return {
    isOwner: user?.role === 'OWNER',
    hasRole: (role: Role) => user?.role === role,
    can: (permission: PermissionCode) => user?.role === 'OWNER' || (user?.permissions ?? []).includes(permission),
  }
}

/** Стартовый экран роли (FR-001): STAFF — касса, OWNER — панель. */
export function homePathFor(role: Role | undefined): string {
  return role === 'STAFF' ? '/pos' : '/dashboard'
}
