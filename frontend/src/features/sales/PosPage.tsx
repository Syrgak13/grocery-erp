import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import Big from 'big.js'
import { Minus, Plus, ScanBarcode, Search, X } from 'lucide-react'
import { useEffect, useId, useMemo, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { problemOf } from '@/shared/api/call'
import { productBatchesQuery, productSearchQuery, queryRoots } from '@/shared/api/lookups'
import { problemText, type Problem } from '@/shared/api/problem'
import {
  isOwnerStoreView,
  type PaymentMethod,
  type ProductView,
  type SaleQuote,
  type SaleView,
} from '@/shared/api/types'
import { useAuth } from '@/shared/auth/useAuth'
import { formatBusinessDate } from '@/shared/lib/dates'
import { formatAmount, formatMoney } from '@/shared/lib/money'
import { formatQuantityNumber } from '@/shared/lib/quantity'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import {
  addProduct,
  applyPrices,
  cartValid,
  clientTotal,
  EMPTY_CART,
  loadStored,
  normalizeDecimal,
  quantityValid,
  receiptPct,
  removeLine,
  requestLines,
  saleRequest,
  saveStored,
  stepQuantity,
  updateLine,
  type Cart,
  type CartLine,
  type PendingSale,
} from './cart'
import { PaymentDialog } from './PaymentDialog'
import { Receipt } from './Receipt'
import { favoritesQuery, lookupProduct, mySummaryQuery, postSale, quote, salesKeys, storeQuery } from './salesApi'

const QUOTE_DELAY_MS = 300
const selectClass = 'h-9 rounded-md border border-input bg-card px-2 text-sm pointer-coarse:h-11'

function useDebounced<T>(value: T, delay: number): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(timer)
  }, [value, delay])
  return debounced
}

/** Индекс строки из поля ошибки сервера «lines[2].quantity». */
function lineIndexOf(field: string | undefined): number | null {
  const match = field ? /^lines\[(\d+)]/.exec(field) : null
  return match ? Number(match[1]) : null
}

/**
 * P12. Касса (FR-091–FR-098): сканер и поиск, избранное, корзина с big.js, скидки, предварительный расчёт
 * на сервере, оплата с ключом идемпотентности и чек. Корзина и неподтверждённая продажа хранятся на
 * устройстве (FR-097): после обрыва связи продажа отправляется повторно с тем же ключом.
 */
export function PosPage() {
  const { t } = useTranslation('sales')
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const storeId = user?.store.id ?? 0
  const userId = user?.id ?? 0
  const initial = useMemo(() => loadStored(storeId, userId), [storeId, userId])
  const [cart, setCart] = useState<Cart>(initial.cart)
  const [pending, setPending] = useState<PendingSale | null>(initial.pending)
  const [paying, setPaying] = useState(false)
  const [notice, setNotice] = useState<{ kind: 'warning' | 'danger'; text: string } | null>(null)
  const [result, setResult] = useState<SaleView | null>(null)
  const [focusUid, setFocusUid] = useState<string | null>(null)
  const scannerRef = useRef<HTMLInputElement>(null)
  const store = useQuery(storeQuery())
  const summary = useQuery(mySummaryQuery())
  const locked = pending !== null

  useEffect(() => saveStored(storeId, userId, { cart, pending }), [storeId, userId, cart, pending])

  const quoteBody = useMemo(
    () => (cartValid(cart) ? JSON.stringify({ lines: requestLines(cart), receiptDiscountPct: receiptPct(cart) }) : null),
    [cart],
  )
  const debouncedBody = useDebounced(quoteBody, QUOTE_DELAY_MS)
  const quoteQuery = useQuery({
    queryKey: [...salesKeys.all, 'quote', debouncedBody] as const,
    queryFn: ({ signal }) => quote(JSON.parse(debouncedBody ?? '{}') as Parameters<typeof quote>[0], signal),
    enabled: debouncedBody !== null && !locked,
    retry: false,
    staleTime: 0,
  })
  const fresh: SaleQuote | null = quoteQuery.data && debouncedBody === quoteBody && !quoteQuery.isError ? quoteQuery.data : null
  const quoteProblem: Problem | null = quoteQuery.isError && debouncedBody === quoteBody ? problemOf(quoteQuery.error) : null
  const errorLine = quoteProblem ? lineIndexOf(quoteProblem.errors?.[0]?.field) : null
  const canPay = !locked && fresh !== null && cart.lines.length > 0

  const finish = (sale: SaleView) => {
    setPending(null)
    setCart(EMPTY_CART)
    setPaying(false)
    setNotice(null)
    setResult(sale)
    void queryClient.invalidateQueries({ queryKey: salesKeys.all })
    void queryClient.invalidateQueries({ queryKey: queryRoots.products })
    void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
  }

  const send = useMutation({
    mutationFn: (sale: PendingSale) => postSale(sale.body, sale.key),
    onSuccess: finish,
    onError: (error) => {
      const problem = problemOf(error)
      if (problem.status === 0) {
        // Ответа нет: продажа могла пройти. Ключ остаётся — повтор не создаст вторую (AC-POS-04)
        setPaying(false)
        setNotice({ kind: 'danger', text: t('payment.networkError') })
        return
      }
      setPending(null)
      if (problem.code === 'PRICE_CHANGED') {
        const lines = (problem.params?.lines as { line: number; price: string }[] | undefined) ?? []
        setCart((current) => applyPrices(current, lines))
        setPaying(false)
        setNotice({ kind: 'warning', text: t('pos.priceChanged') })
      }
    },
  })

  const pay = (method: PaymentMethod, received: string | null, key: string) => {
    if (!fresh) return
    const body = saleRequest(cart, method, fresh.totalAmount, received === null ? null : normalizeDecimal(received))
    const sale = { key, body }
    setPending(sale)
    send.mutate(sale)
  }

  const add = (product: ProductView, quantity?: string) => {
    if (locked) return
    setResult(null)
    setNotice(null)
    const qty = quantity ?? (product.unit === 'PCS' ? '1' : '')
    setCart((current) => {
      const next = addProduct(current, product, qty)
      if (qty === '') setFocusUid(next.lines[next.lines.length - 1]?.uid ?? null)
      return next
    })
    if (qty !== '') scannerRef.current?.focus()
  }

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'F2') {
        event.preventDefault()
        scannerRef.current?.focus()
      } else if (event.key === 'F9' && !paying) {
        event.preventDefault()
        if (canPay) setPaying(true)
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [canPay, paying])

  const staffLimit = store.data && !isOwnerStoreView(store.data) ? store.data.staffDiscountLimitPct : null
  const displayTotal = fresh ? fresh.totalAmount : clientTotal(cart).toFixed(2)

  if (result) {
    return (
      <ResultView
        sale={result}
        storeName={user?.store.name ?? ''}
        storeAddress={store.data?.address ?? null}
        onNext={() => {
          setResult(null)
          setTimeout(() => scannerRef.current?.focus(), 0)
        }}
      />
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('pos.title')}
        description={
          summary.data ? t('pos.mySales', { count: summary.data.count, total: formatMoney(summary.data.totalAmount) }) : undefined
        }
      />
      {pending && (
        <Alert variant="warning" className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <p className="font-semibold">{t('pos.pendingTitle')}</p>
            <p>{t('pos.pendingText')}</p>
          </div>
          <Button disabled={send.isPending} onClick={() => send.mutate(pending)}>
            {t('pos.pendingResend')}
          </Button>
        </Alert>
      )}
      {notice && <Alert variant={notice.kind}>{notice.text}</Alert>}
      <div className="grid gap-4 lg:grid-cols-[minmax(0,62fr)_minmax(0,38fr)]">
        <div className="flex flex-col gap-4">
          <Scanner inputRef={scannerRef} disabled={locked} onPick={add} />
          <CartTable
            cart={cart}
            quote={fresh}
            problem={quoteProblem}
            errorLine={errorLine}
            locked={locked}
            focusUid={focusUid}
            onFocused={() => setFocusUid(null)}
            onChange={setCart}
          />
        </div>
        <div className="flex flex-col gap-4">
          {/* Чек как в макете «Свежий рынок» (D-066): пунктир между строками, крупный зелёный итог */}
          <Card>
            <CardContent className="flex flex-col gap-3 pt-5">
              <div className="flex items-baseline justify-between gap-2">
                <h2 className="text-lg font-extrabold">{t('pos.receiptTitle')}</h2>
                <p className="text-sm text-muted-foreground">{t('pos.summaryLines', { count: cart.lines.length })}</p>
              </div>
              <div className="flex justify-between border-b border-dashed pb-2 text-sm">
                <span>{t('pos.gross')}</span>
                <span className="tabular-nums">{fresh ? formatMoney(fresh.grossAmount) : t('pos.preliminary')}</span>
              </div>
              <div className="flex justify-between text-sm">
                <span>{t('pos.discounts')}</span>
                <span className="tabular-nums">{fresh ? formatMoney(fresh.discountAmount) : t('pos.preliminary')}</span>
              </div>
              <div className="flex items-baseline justify-between">
                <span className="font-semibold">{t('pos.toPay')}</span>
                <span className="text-4xl font-extrabold tracking-tight text-primary tabular-nums" data-testid="pos-total">
                  {formatMoney(displayTotal)}
                </span>
              </div>
              {!fresh && cart.lines.length > 0 && !quoteProblem && (
                <p className="text-right text-xs text-muted-foreground">{t('pos.recalculating')}</p>
              )}
              <ReceiptDiscount cart={cart} locked={locked} onChange={setCart} />
              {staffLimit && <p className="text-xs text-muted-foreground">{t('pos.limit', { limit: formatAmount(staffLimit) })}</p>}
              {quoteProblem && errorLine === null && <Alert variant="danger">{problemText(quoteProblem)}</Alert>}
              <Button size="lg" className="h-16 rounded-xl text-lg font-bold" disabled={!canPay} onClick={() => setPaying(true)}>
                {t('pos.pay')} <span className="text-xs font-normal">{t('pos.payHint')}</span>
              </Button>
              {quoteProblem && <p className="text-center text-xs text-muted-foreground">{t('pos.fixLines')}</p>}
              {cart.lines.length > 0 && !locked && (
                <Button variant="ghost" onClick={() => setCart(EMPTY_CART)}>
                  {t('pos.clear')}
                </Button>
              )}
            </CardContent>
          </Card>
          <Favorites disabled={locked} onPick={add} />
        </div>
      </div>
      {paying && fresh && (
        <PaymentDialog
          total={fresh.totalAmount}
          sending={send.isPending}
          error={send.isError && problemOf(send.error).status !== 0 && problemOf(send.error).code !== 'PRICE_CHANGED' ? problemText(problemOf(send.error)) : null}
          onCancel={() => {
            setPaying(false)
            send.reset()
          }}
          onPay={pay}
        />
      )}
    </div>
  )
}

function Scanner({
  inputRef,
  disabled,
  onPick,
}: {
  inputRef: React.RefObject<HTMLInputElement | null>
  disabled: boolean
  onPick: (product: ProductView, quantity?: string) => void
}) {
  const { t } = useTranslation('sales')
  const inputId = useId()
  const [q, setQ] = useState('')
  const [message, setMessage] = useState<string | null>(null)
  // «3*» перед сканом — количество 3 за одно сканирование (P12.1)
  const match = /^(\d{1,4})\*(.*)$/.exec(q.trim())
  const multiplier = match ? match[1] : undefined
  const term = (match ? (match[2] ?? '') : q).trim()
  const results = useQuery({ ...productSearchQuery(term), enabled: term.length >= 2 })
  const items = term.length >= 2 ? (results.data?.items ?? []) : []

  const pick = (product: ProductView) => {
    onPick(product, multiplier)
    setQ('')
    setMessage(null)
  }

  const submit = async () => {
    if (!term) return
    try {
      const found = await lookupProduct(term)
      if (found) {
        pick(found)
        return
      }
    } catch (error) {
      setMessage(problemText(problemOf(error)))
      return
    }
    const only = items.length === 1 ? items[0] : undefined
    if (only) {
      pick(only)
    } else if (items.length === 0) {
      setMessage(t('pos.notFound', { q: term }))
    }
  }

  return (
    <div className="flex flex-col gap-1.5">
      <Label htmlFor={inputId}>{t('pos.scanner')}</Label>
      <div className="relative">
        <Search className="pointer-events-none absolute left-4 top-1/2 size-5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
        <Input
          ref={inputRef}
          id={inputId}
          type="search"
          autoFocus
          autoComplete="off"
          disabled={disabled}
          className="h-14 rounded-2xl pl-12 text-lg shadow-sm"
          placeholder={t('pos.scannerHint')}
          value={q}
          onChange={(event) => {
            setQ(event.target.value)
            setMessage(null)
          }}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault()
              void submit()
            } else if (event.key === 'Escape') {
              setQ('')
            }
          }}
        />
      </div>
      <p aria-live="assertive" className="min-h-5 text-sm text-danger-fg">
        {message}
      </p>
      {items.length > 0 && (
        <ul className="flex flex-col divide-y rounded-2xl border bg-card shadow-sm">
          {items.map((product) => (
            <li key={product.id}>
              <button
                type="button"
                className="flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-sm hover:bg-muted"
                onClick={() => pick(product)}
              >
                <span>{product.name}</span>
                <span className="tabular-nums text-muted-foreground">{formatMoney(product.retailPrice)}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
      {term.length >= 2 && results.data && items.length === 0 && !message && (
        <p className="text-sm text-muted-foreground">{t('pos.noResults')}</p>
      )}
    </div>
  )
}

function CartTable({
  cart,
  quote,
  problem,
  errorLine,
  locked,
  focusUid,
  onFocused,
  onChange,
}: {
  cart: Cart
  quote: SaleQuote | null
  problem: Problem | null
  errorLine: number | null
  locked: boolean
  focusUid: string | null
  onFocused: () => void
  onChange: (update: (cart: Cart) => Cart) => void
}) {
  const { t } = useTranslation('sales')
  if (cart.lines.length === 0) {
    return (
      <Card>
        <CardContent className="flex flex-col items-center gap-2 py-12 text-muted-foreground">
          <ScanBarcode className="size-12" aria-hidden />
          <p>{t('pos.emptyCart')}</p>
        </CardContent>
      </Card>
    )
  }
  return (
    <Card>
      <ul className="flex flex-col divide-y divide-dashed" aria-label={t('pos.title')}>
        {cart.lines.map((line, index) => (
          <CartRow
            key={line.uid}
            line={line}
            index={index}
            quote={quote}
            problem={errorLine === index ? problem : null}
            locked={locked}
            autoFocus={focusUid === line.uid}
            onFocused={onFocused}
            onChange={onChange}
          />
        ))}
      </ul>
    </Card>
  )
}

function CartRow({
  line,
  index,
  quote,
  problem,
  locked,
  autoFocus,
  onFocused,
  onChange,
}: {
  line: CartLine
  index: number
  quote: SaleQuote | null
  problem: Problem | null
  locked: boolean
  autoFocus: boolean
  onFocused: () => void
  onChange: (update: (cart: Cart) => Cart) => void
}) {
  const { t } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const [choosing, setChoosing] = useState(line.manualBatchId !== null)
  const quoted = quote?.lines[index]
  const warnings = quote?.warnings.filter((warning) => warning.line === index) ?? []
  const valid = quantityValid(line.quantity, line.unit)
  const patch = (value: Partial<CartLine>) => onChange((cart) => updateLine(cart, line.uid, value))
  const lineError =
    problem?.code === 'STOCK_INSUFFICIENT'
      ? t('pos.available', {
          available: `${formatQuantityNumber(String(problem.params?.available ?? '0'), line.unit)} ${tc(`units.${line.unit}`)}`,
        })
      : problem
        ? problemText(problem)
        : null

  return (
    <li className="flex flex-col gap-2 p-3" data-testid="cart-line">
      <div className="flex flex-wrap items-center gap-2">
        <div className="min-w-40 flex-1">
          <p className="font-medium">{line.name}</p>
          <p className="text-xs text-muted-foreground tabular-nums">
            {formatMoney(line.price)} / {tc(`units.${line.unit}`)}
          </p>
        </div>
        <div className="flex items-center gap-1">
          {line.unit === 'PCS' && (
            <Button
              size="icon"
              variant="outline"
              disabled={locked}
              aria-label={t('pos.decrease', { name: line.name })}
              onClick={() => onChange((cart) => stepQuantity(cart, line.uid, -1))}
            >
              <Minus />
            </Button>
          )}
          <Input
            aria-label={t('pos.quantityOf', { name: line.name })}
            inputMode="decimal"
            className="w-24 text-right tabular-nums"
            disabled={locked}
            aria-invalid={!valid}
            value={line.quantity}
            ref={(element) => {
              if (element && autoFocus) {
                element.focus()
                onFocused()
              }
            }}
            onChange={(event) => patch({ quantity: event.target.value })}
          />
          {line.unit === 'PCS' && (
            <Button
              size="icon"
              variant="outline"
              disabled={locked}
              aria-label={t('pos.increase', { name: line.name })}
              onClick={() => onChange((cart) => stepQuantity(cart, line.uid, 1))}
            >
              <Plus />
            </Button>
          )}
        </div>
        <span className="w-28 text-right font-semibold tabular-nums">
          {quoted ? formatAmount(quoted.totalAmount) : valid ? formatAmount(new Big(normalizeDecimal(line.quantity)).times(line.price)) : tc('dash')}
        </span>
        <Button
          size="icon"
          variant="ghost"
          disabled={locked}
          aria-label={t('pos.remove', { name: line.name })}
          onClick={() => onChange((cart) => removeLine(cart, line.uid))}
        >
          <X />
        </Button>
      </div>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <select
          aria-label={t('pos.discountType', { name: line.name })}
          className={selectClass}
          disabled={locked}
          value={line.discount?.type ?? ''}
          onChange={(event) => {
            const type = event.target.value
            patch({ discount: type === 'PERCENT' || type === 'AMOUNT' ? { type, value: line.discount?.value ?? '' } : null })
          }}
        >
          <option value="">{t('pos.noDiscount')}</option>
          <option value="PERCENT">{t('pos.percent')}</option>
          <option value="AMOUNT">{t('pos.amount')}</option>
        </select>
        {line.discount && (
          <Input
            aria-label={t('pos.discountValue', { name: line.name })}
            inputMode="decimal"
            className="h-9 w-24"
            disabled={locked}
            value={line.discount.value}
            onChange={(event) => patch({ discount: line.discount ? { ...line.discount, value: event.target.value } : null })}
          />
        )}
        {quoted && new Big(quoted.markdownAmount).gt(0) && (
          <Badge variant="info">{t('pos.markdown', { amount: formatAmount(quoted.markdownAmount) })}</Badge>
        )}
        {warnings.map((warning) => (
          <Badge key={warning.code} variant="warning">
            {warning.code === 'BELOW_COST' ? t('pos.belowCost') : t('pos.expiresSoon')}
          </Badge>
        ))}
        {!choosing && !locked && (
          <Button size="sm" variant="ghost" onClick={() => setChoosing(true)}>
            {t('pos.chooseBatch')}
          </Button>
        )}
        {choosing && <BatchPicker line={line} disabled={locked} onPick={(manualBatchId) => patch({ manualBatchId })} />}
      </div>
      {!valid && line.quantity !== '' && <p className="text-sm text-danger-fg">{t('pos.invalidQuantity')}</p>}
      {lineError && (
        <p role="alert" className="text-sm text-danger-fg">
          {lineError}
        </p>
      )}
    </li>
  )
}

/** BR-033: ручной выбор годной незаблокированной партии; остаток строки распределяется по FEFO. */
function BatchPicker({ line, disabled, onPick }: { line: CartLine; disabled: boolean; onPick: (batchId: number | null) => void }) {
  const { t } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const batches = useQuery(productBatchesQuery(line.productId, false))
  const usable = (batches.data ?? []).filter((batch) => batch.status === 'ACTIVE' && !batch.expired)
  return (
    <span className="flex items-center gap-2">
      <select
        aria-label={t('pos.batch', { name: line.name })}
        className={selectClass}
        disabled={disabled}
        value={line.manualBatchId ?? ''}
        onChange={(event) => onPick(Number(event.target.value) || null)}
      >
        <option value="">{t('pos.batchAuto')}</option>
        {usable.map((batch) => {
          const qty = `${formatQuantityNumber(batch.qtyOnHand, line.unit)} ${tc(`units.${line.unit}`)}`
          return (
            <option key={batch.id} value={batch.id}>
              {batch.expiryDate
                ? t('pos.batchOption', { number: batch.number, expiry: formatBusinessDate(batch.expiryDate), qty })
                : t('pos.batchOptionNoExpiry', { number: batch.number, qty })}
            </option>
          )
        })}
      </select>
      <span className="text-xs text-muted-foreground">{t('pos.batchAudit')}</span>
    </span>
  )
}

function ReceiptDiscount({ cart, locked, onChange }: { cart: Cart; locked: boolean; onChange: (update: (cart: Cart) => Cart) => void }) {
  const { t } = useTranslation('sales')
  const inputId = useId()
  return (
    <div className="flex items-center justify-between gap-2">
      <Label htmlFor={inputId}>{t('pos.receiptDiscount')}</Label>
      <Input
        id={inputId}
        inputMode="decimal"
        className="h-9 w-24 text-right"
        disabled={locked || cart.lines.length === 0}
        value={cart.receiptPct}
        onChange={(event) => {
          const value = event.target.value
          onChange((current) => ({ ...current, receiptPct: value }))
        }}
      />
    </div>
  )
}

function Favorites({ disabled, onPick }: { disabled: boolean; onPick: (product: ProductView) => void }) {
  const { t } = useTranslation('sales')
  const favorites = useQuery(favoritesQuery())
  return (
    <Card>
      <CardContent className="flex flex-col gap-2 pt-4">
        <h2 className="text-lg font-extrabold">{t('pos.favorites')}</h2>
        {favorites.data && favorites.data.length === 0 && <p className="text-sm text-muted-foreground">{t('pos.noFavorites')}</p>}
        <div className="grid grid-cols-2 gap-2 xl:grid-cols-3">
          {(favorites.data ?? []).map((product) => (
            <Button
              key={product.id}
              variant="outline"
              className="h-auto min-h-24 flex-col items-start justify-between gap-2 whitespace-normal rounded-2xl border-border bg-card p-3 text-left hover:border-primary hover:bg-primary-soft"
              disabled={disabled}
              onClick={() => onPick(product)}
            >
              <span className="text-sm font-semibold leading-snug">{product.name}</span>
              {product.retailPrice && <span className="text-lg font-extrabold tabular-nums">{formatMoney(product.retailPrice)}</span>}
            </Button>
          ))}
        </div>
      </CardContent>
    </Card>
  )
}

function ResultView({
  sale,
  storeName,
  storeAddress,
  onNext,
}: {
  sale: SaleView
  storeName: string
  storeAddress: string | null
  onNext: () => void
}) {
  const { t } = useTranslation('sales')
  return (
    <div className="flex flex-col items-center gap-4">
      <Alert variant="success" className="w-full max-w-md text-center">
        <p className="text-lg font-semibold">{t('result.title')}</p>
        <p>{t('result.number', { number: sale.number })}</p>
        {sale.changeAmount && <p className="text-2xl font-bold">{t('result.change', { amount: formatMoney(sale.changeAmount) })}</p>}
      </Alert>
      <div className="flex gap-2">
        <Button variant="outline" onClick={() => window.print()}>
          {t('result.print')}
        </Button>
        <Button autoFocus onClick={onNext}>
          {t('result.next')}
        </Button>
      </div>
      <Receipt sale={sale} storeName={storeName} storeAddress={storeAddress} />
    </div>
  )
}
