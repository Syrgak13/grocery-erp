import { useQuery } from '@tanstack/react-query'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { productSearchQuery } from '@/shared/api/lookups'
import type { ProductView } from '@/shared/api/types'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'

/** Поиск товара по названию, коду или штрихкоду; Enter после сканера выбирает единственный результат. */
export function ProductSearch({ label, onPick }: { label: string; onPick: (product: ProductView) => void }) {
  const { t } = useTranslation('stock')
  const inputId = useId()
  const [q, setQ] = useState('')
  const term = q.trim()
  const results = useQuery(productSearchQuery(term))
  const items = term ? (results.data?.items ?? []) : []
  const pick = (product: ProductView) => {
    onPick(product)
    setQ('')
  }

  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={inputId}>{label}</Label>
      <Input
        id={inputId}
        type="search"
        autoComplete="off"
        placeholder={t('writeOffForm.productPlaceholder')}
        value={q}
        onChange={(event) => setQ(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === 'Enter') {
            event.preventDefault()
            if (items.length === 1 && items[0]) {
              pick(items[0])
            }
          }
        }}
      />
      {term && results.data && items.length === 0 && <p className="text-sm text-muted-foreground">{t('writeOffForm.noProducts')}</p>}
      {items.length > 0 && (
        <ul className="flex flex-col divide-y rounded-md border">
          {items.map((product) => (
            <li key={product.id}>
              <button
                type="button"
                className="flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-sm hover:bg-muted"
                onClick={() => pick(product)}
              >
                <span>{product.name}</span>
                <span className="font-mono text-xs text-muted-foreground">{product.code}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
