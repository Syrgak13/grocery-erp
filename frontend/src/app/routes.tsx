import { Outlet, type RouteObject } from 'react-router'
import { NotFoundPage } from '@/features/system/NotFoundPage'
import { RequireAuth, RequirePermission, RequireRole } from '@/shared/auth/guards'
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
          { path: '/dashboard', lazy: async () => ({ Component: (await import('@/features/dashboard/DashboardPage')).DashboardPage }) },
          { path: '/pos', lazy: async () => ({ Component: (await import('@/features/sales/PosPage')).PosPage }) },
          { path: '/sales', lazy: async () => ({ Component: (await import('@/features/sales/SalesListPage')).SalesListPage }) },
          { path: '/sales/:id', lazy: async () => ({ Component: (await import('@/features/sales/SaleDetailPage')).SaleDetailPage }) },
          { path: '/expiry', lazy: async () => ({ Component: (await import('@/features/expiry/ExpiryPage')).ExpiryPage }) },
          { path: '/returns', lazy: async () => ({ Component: (await import('@/features/returns/ReturnsPage')).ReturnsPage }) },
          { path: '/returns/new', lazy: async () => ({ Component: (await import('@/features/returns/NewReturnPage')).NewReturnPage }) },
          { path: '/returns/:id', lazy: async () => ({ Component: (await import('@/features/returns/ReturnDetailPage')).ReturnDetailPage }) },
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
          { path: '/movements', lazy: async () => ({ Component: (await import('@/features/catalog/MovementsPage')).MovementsPage }) },
          {
            path: '/suppliers',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [
              { index: true, lazy: async () => ({ Component: (await import('@/features/suppliers/SuppliersPage')).SuppliersPage }) },
              { path: ':id', lazy: async () => ({ Component: (await import('@/features/suppliers/SupplierHistoryPage')).SupplierHistoryPage }) },
            ],
          },
          {
            path: '/purchases',
            element: (
              <RequirePermission permission="purchase.receive">
                <Outlet />
              </RequirePermission>
            ),
            children: [
              { index: true, lazy: async () => ({ Component: (await import('@/features/purchases/PurchaseListPage')).PurchaseListPage }) },
              { path: 'new', lazy: async () => ({ Component: (await import('@/features/purchases/PurchasePage')).PurchasePage }) },
              { path: ':id', lazy: async () => ({ Component: (await import('@/features/purchases/PurchasePage')).PurchasePage }) },
            ],
          },
          {
            path: '/replenishment',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/replenishment/ReplenishmentPage')).ReplenishmentPage }) }],
          },
          {
            path: '/purchase-orders',
            element: (
              <RequirePermission permission="purchase.receive">
                <Outlet />
              </RequirePermission>
            ),
            children: [
              { index: true, lazy: async () => ({ Component: (await import('@/features/orders/PurchaseOrdersPage')).PurchaseOrdersPage }) },
              {
                path: ':id',
                element: (
                  <RequireRole role="OWNER">
                    <Outlet />
                  </RequireRole>
                ),
                children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/orders/PurchaseOrderPage')).PurchaseOrderPage }) }],
              },
            ],
          },
          {
            path: '/write-offs',
            element: (
              <RequirePermission permission="stock.writeoff">
                <Outlet />
              </RequirePermission>
            ),
            children: [
              { index: true, lazy: async () => ({ Component: (await import('@/features/stock/WriteOffListPage')).WriteOffListPage }) },
              { path: 'new', lazy: async () => ({ Component: (await import('@/features/stock/WriteOffFormPage')).WriteOffFormPage }) },
              { path: ':id', lazy: async () => ({ Component: (await import('@/features/stock/WriteOffDetailPage')).WriteOffDetailPage }) },
            ],
          },
          {
            path: '/stock-counts',
            element: (
              <RequirePermission permission="stock.count">
                <Outlet />
              </RequirePermission>
            ),
            children: [
              { index: true, lazy: async () => ({ Component: (await import('@/features/stock/StockCountListPage')).StockCountListPage }) },
              { path: ':id', lazy: async () => ({ Component: (await import('@/features/stock/StockCountPage')).StockCountPage }) },
            ],
          },
          {
            path: '/catalog/import',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/catalog/ImportPage')).ImportPage }) }],
          },
          {
            path: '/expenses',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/expenses/ExpensesPage')).ExpensesPage }) }],
          },
          {
            path: '/audit-log',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/audit/AuditLogPage')).AuditLogPage }) }],
          },
          {
            path: '/reports',
            element: (
              <RequireRole role="OWNER">
                <Outlet />
              </RequireRole>
            ),
            children: [{ index: true, lazy: async () => ({ Component: (await import('@/features/reports/ReportsPage')).ReportsPage }) }],
          },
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
