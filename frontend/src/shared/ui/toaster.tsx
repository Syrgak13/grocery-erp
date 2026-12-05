import { Toaster as SonnerToaster } from 'sonner'

/**
 * Уведомления. Цвета — из токенов темы, как у Alert: стандартные «rich colors» sonner дают контраст 4,25:1
 * у зелёного текста, ниже WCAG 2.1 AA (NFR-080, найдено axe в Фазе 6).
 */
export function Toaster() {
  return (
    <SonnerToaster
      position="bottom-right"
      duration={4000}
      closeButton
      toastOptions={{
        classNames: {
          toast: 'text-sm',
          success: '!border-success-icon/30 !bg-success-bg !text-success-fg',
          error: '!border-danger-icon/30 !bg-danger-bg !text-danger-fg',
          warning: '!border-warning-icon/30 !bg-warning-bg !text-warning-fg',
          info: '!border-info-icon/30 !bg-info-bg !text-info-fg',
        },
      }}
    />
  )
}
