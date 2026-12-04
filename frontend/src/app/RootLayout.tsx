import { Navigate, Outlet } from 'react-router'
import { AuthProvider } from '@/shared/auth/AuthProvider'
import { homePathFor, useAuth } from '@/shared/auth/useAuth'
import { Toaster } from '@/shared/ui/toaster'

export function RootLayout() {
  return (
    <AuthProvider>
      <Outlet />
      <Toaster />
    </AuthProvider>
  )
}

export function HomeRedirect() {
  const { user } = useAuth()
  return <Navigate to={homePathFor(user?.role)} replace />
}
