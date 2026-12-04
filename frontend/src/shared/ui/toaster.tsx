import { Toaster as SonnerToaster } from 'sonner'

/** Уведомления о завершённых действиях (UI_UX §7.3): внизу справа, 4 с. */
export function Toaster() {
  return <SonnerToaster position="bottom-right" duration={4000} richColors closeButton />
}
