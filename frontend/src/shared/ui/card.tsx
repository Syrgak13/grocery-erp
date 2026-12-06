import type { ComponentProps } from 'react'
import { cn } from '@/shared/lib/cn'

// Карточка shadcn/ui: белая поверхность, граница border, радиус lg.
export function Card({ className, ...props }: ComponentProps<'div'>) {
  return <div className={cn('rounded-[20px] border border-border/70 bg-card text-card-foreground shadow-[0_1px_2px_rgba(14,26,20,0.05),0_8px_24px_rgba(14,26,20,0.06)]', className)} {...props} />
}

export function CardHeader({ className, ...props }: ComponentProps<'div'>) {
  return <div className={cn('flex flex-col gap-1.5 p-6', className)} {...props} />
}

export function CardTitle({ className, ...props }: ComponentProps<'h1'>) {
  return <h1 className={cn('text-2xl font-extrabold leading-8 tracking-tight', className)} {...props} />
}

export function CardDescription({ className, ...props }: ComponentProps<'p'>) {
  return <p className={cn('text-muted-foreground', className)} {...props} />
}

export function CardContent({ className, ...props }: ComponentProps<'div'>) {
  return <div className={cn('p-6 pt-0', className)} {...props} />
}
