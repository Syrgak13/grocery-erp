import Big from 'big.js'
import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { PAYMENT_METHODS, type PaymentMethod } from '@/shared/api/types'
import { formatMoney } from '@/shared/lib/money'
import { cn } from '@/shared/lib/cn'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogTitle } from '@/shared/ui/dialog'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { changeDue, normalizeDecimal } from './cart'

/**
 * P12.4. Оплата (FR-094): один способ на чек, наличные со сдачей. Ключ идемпотентности создаётся при
 * открытии диалога (BR-050) и не меняется при повторной отправке той же продажи.
 */
export function PaymentDialog({
  total,
  sending,
  error,
  onCancel,
  onPay,
}: {
  total: string
  sending: boolean
  error: string | null
  onCancel: () => void
  onPay: (method: PaymentMethod, received: string | null, key: string) => void
}) {
  const { t } = useTranslation('sales')
  const { t: tc } = useTranslation()
  const receivedId = useId()
  const key = useRef(crypto.randomUUID())
  const submitted = useRef(false)
  const [method, setMethod] = useState<PaymentMethod>('CASH')
  const [received, setReceived] = useState(new Big(total).toFixed(2))
  const change = method === 'CASH' ? changeDue(total, received) : null
  const valid = /^\d+([.,]\d{1,2})?$/.test(normalizeDecimal(received))
  const short = method === 'CASH' && valid && change === null ? new Big(total).minus(normalizeDecimal(received)) : null
  const ready = method !== 'CASH' || change !== null

  useEffect(() => {
    if (!sending) submitted.current = false
  }, [sending])

  const submit = () => {
    // Повторный Enter во время отправки игнорируется (P12.4)
    if (!ready || sending || submitted.current) return
    submitted.current = true
    onPay(method, method === 'CASH' ? received : null, key.current)
  }

  return (
    <Dialog open onOpenChange={(open) => !open && !sending && onCancel()}>
      <DialogContent
        onKeyDown={(event) => {
          if (event.key === 'F9') {
            event.preventDefault()
            setMethod(event.shiftKey ? 'TRANSFER' : 'CASH')
          } else if (event.key === 'F10') {
            event.preventDefault()
            setMethod('CARD')
          }
        }}
      >
        <DialogTitle>{t('payment.title')}</DialogTitle>
        <DialogDescription className="text-2xl font-bold text-foreground">{t('payment.toPay', { total: formatMoney(total) })}</DialogDescription>
        <form
          className="flex flex-col gap-4"
          onSubmit={(event) => {
            event.preventDefault()
            submit()
          }}
        >
          <div role="radiogroup" aria-label={t('payment.title')} className="grid grid-cols-3 gap-2">
            {PAYMENT_METHODS.map((item) => (
              <Button
                key={item}
                type="button"
                role="radio"
                aria-checked={method === item}
                variant={method === item ? 'default' : 'outline'}
                className={cn('h-14')}
                disabled={sending}
                onClick={() => setMethod(item)}
              >
                {t(`payment.methods.${item}`)}
              </Button>
            ))}
          </div>
          {method === 'CASH' ? (
            <div className="flex flex-col gap-2">
              <Label htmlFor={receivedId}>{t('payment.received')}</Label>
              <Input
                id={receivedId}
                autoFocus
                inputMode="decimal"
                className="h-12 text-lg"
                disabled={sending}
                value={received}
                onFocus={(event) => event.target.select()}
                onChange={(event) => setReceived(event.target.value)}
              />
              {change && (
                <p className="text-2xl font-bold" data-testid="change">
                  {t('payment.change')}: {formatMoney(change)}
                </p>
              )}
              {short && <p className="text-danger-fg">{t('payment.short', { amount: formatMoney(short) })}</p>}
            </div>
          ) : (
            <Alert variant="info">{t('payment.terminal')}</Alert>
          )}
          {error && <Alert variant="danger">{error}</Alert>}
          <DialogFooter>
            <Button type="button" variant="outline" disabled={sending} onClick={onCancel}>
              {tc('actions.cancel')}
            </Button>
            <Button type="submit" disabled={!ready || sending}>
              {sending ? t('payment.sending') : t('payment.submit')}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
