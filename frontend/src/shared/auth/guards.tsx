import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import type { PermissionCode, Role } from '@/shared/api/types'
import { ForbiddenState } from '@/shared/ui/forbidden-state'
import { FullScreenLoader } from '@/shared/ui/full-screen-loader'
import { useAuth } from './useAuth'

/** Только для вошедших; иначе — на вход с возвратом (`?next=`). Временный пароль — сначала смена (FR-008). */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, user } = useAuth()
  const location = useLocation()
  if (status === 'loading') {
    return <FullScreenLoader />
  }
  if (status === 'anonymous' || !user) {
    const next = encodeURIComponent(location.pathname + location.search)
    return <Navigate to={`/login?next=${next}`} replace />
  }
  if (user.mustChangePassword && location.pathname !== '/change-password') {
    return <Navigate to="/change-password" replace />
  }
  return children
}

/** Раздел только для роли (FR-010); прямой переход без права — страница 403 без данных раздела (P26). */
export function RequireRole({ role, children }: { role: Role; children: ReactNode }) {
  const { user } = useAuth()
  return user?.role === role ? children : <ForbiddenState />
}

export function RequirePermission({ permission, children }: { permission: PermissionCode; children: ReactNode }) {
  const { user } = useAuth()
  const allowed = user?.role === 'OWNER' || (user?.permissions ?? []).includes(permission)
  return allowed ? children : <ForbiddenState />
}
