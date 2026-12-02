import type { RouteObject } from 'react-router'
import { NotFoundPage } from '@/features/system/NotFoundPage'
import { StartPage } from '@/features/system/StartPage'
import { RootErrorBoundary } from './RootErrorBoundary'

/**
 * Маршруты SPA (ARCHITECTURE §6.3). Каждая функция будет добавлять свои маршруты
 * через features/<x>/routes.tsx с ленивой загрузкой.
 */
export const routes: RouteObject[] = [
  {
    path: '/',
    errorElement: <RootErrorBoundary />,
    children: [
      { index: true, element: <StartPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
]
