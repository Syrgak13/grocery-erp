import { Outlet, type RouteObject } from 'react-router'
import { NotFoundPage } from '@/features/system/NotFoundPage'
import { RequireAuth, RequireRole } from '@/shared/auth/guards'
import { AppShell } from './AppShell'
import { RootErrorBoundary } from './RootErrorBoundary'
import { HomeRedirect, RootLayout } from './RootLayout'

/**
 * Маршруты SPA (ARCHITECTURE §6.3). Страницы функций загружаются лениво — касса и вход
 * не тянут код разделов владельца. Права проверяет сервер; здесь только навигация (FR-010).
 */
export const routes: RouteObject[] = [
  {
    element: <RootLayout />,
    errorElement: <RootErrorBoundary />,
    children: [
      { path: '/login', lazy: async () => ({ Component: (await import('@/features/auth/LoginPage')).LoginPage }) },
      { path: '/register', lazy: async () => ({ Component: (await import('@/features/auth/RegisterPage')).RegisterPage }) },
      {
        path: '/change-password',
        element: (
          <RequireAuth>
            <Outlet />
          </RequireAuth>
        ),
        children: [
          { index: true, lazy: async () => ({ Component: (await import('@/features/auth/ChangePasswordPage')).ChangePasswordPage }) },
        ],
      },
      {
        element: (
          <RequireAuth>
            <AppShell />
          </RequireAuth>
        ),
        children: [
          { index: true, element: <HomeRedirect /> },
          { path: '/dashboard', lazy: async () => ({ Component: (await import('@/features/system/PlaceholderPages')).DashboardPlaceholder }) },
          { path: '/pos', lazy: async () => ({ Component: (await import('@/features/system/PlaceholderPages')).PosPlaceholder }) },
          { path: '/catalog/products', lazy: async () => ({ Component: (await import('@/features/catalog/ProductListPage')).ProductListPage }) },
          {
            path: '/catalog/products/new',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/catalog/ProductFormPage')).ProductFormPage }) }],
          },
          { path: '/catalog/products/:id', lazy: async () => ({ Component: (await import('@/features/catalog/ProductDetailPage')).ProductDetailPage }) },
          {
            path: '/catalog/products/:id/edit',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/catalog/ProductFormPage')).ProductFormPage }) }],
          },
          { path: '/catalog/categories', lazy: async () => ({ Component: (await import('@/features/catalog/CategoriesPage')).CategoriesPage }) },
          { path: '/profile', lazy: async () => ({ Component: (await import('@/features/auth/ProfilePage')).ProfilePage }) },
          { path: '/settings', lazy: async () => ({ Component: (await import('@/features/settings/SettingsPage')).SettingsPage }) },
          {
            path: '/staff',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [
              { index: true, lazy: async () => ({ Component: (await import('@/features/staff/StaffListPage')).StaffListPage }) },
              { path: ':id', lazy: async () => ({ Component: (await import('@/features/staff/StaffDetailPage')).StaffDetailPage }) },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
