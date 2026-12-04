import type { ComponentProps } from 'react'
import { cn } from '@/shared/lib/cn'

// Поле ввода shadcn/ui: высота 40 px (48 px на сенсорных экранах), ошибка — рамка destructive.
export function Input({ className, type = 'text', ...props }: ComponentProps<'input'>) {
  return (
    <input
      type={type}
      className={cn(
        'flex h-10 w-full rounded-md border border-input bg-card px-3 py-2 text-sm placeholder:text-subtle-foreground',
        'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1',
        'disabled:cursor-not-allowed disabled:opacity-50 aria-invalid:border-destructive pointer-coarse:h-12',
        className,
      )}
      {...props}
    />
  )
}
