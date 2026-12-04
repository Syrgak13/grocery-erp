import { cva, type VariantProps } from 'class-variance-authority'
import type { ComponentProps } from 'react'
import { cn } from '@/shared/lib/cn'

const alertVariants = cva('rounded-md border px-4 py-3 text-sm', {
  variants: {
    variant: {
      info: 'border-info-icon/30 bg-info-bg text-info-fg',
      success: 'border-success-icon/30 bg-success-bg text-success-fg',
      warning: 'border-warning-icon/30 bg-warning-bg text-warning-fg',
      danger: 'border-danger-icon/30 bg-danger-bg text-danger-fg',
    },
  },
  defaultVariants: { variant: 'info' },
})

/** Сообщение на странице. Ошибки объявляются программам чтения с экрана сразу (role=alert). */
export function Alert({ className, variant, ...props }: ComponentProps<'div'> & VariantProps<typeof alertVariants>) {
  return (
    <div
      role={variant === 'danger' ? 'alert' : 'status'}
      className={cn(alertVariants({ variant }), className)}
      {...props}
    />
  )
}
