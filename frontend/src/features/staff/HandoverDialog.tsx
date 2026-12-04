import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from '@/shared/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/shared/ui/dialog'

export interface Handover {
  login: string
  password: string
}

/** «Передайте сотруднику» (P21): логин и временный пароль показываются один раз. */
export function HandoverDialog({ handover, onClose }: { handover: Handover | null; onClose: () => void }) {
  const { t } = useTranslation('staff')
  const { t: tc } = useTranslation()
  const [copied, setCopied] = useState(false)

  const copy = async () => {
    if (!handover) return
    try {
      await navigator.clipboard.writeText(`${handover.login}\n${handover.password}`)
      setCopied(true)
    } catch {
      setCopied(false)
    }
  }

  return (
    <Dialog
      open={handover !== null}
      onOpenChange={(open) => {
        if (!open) {
          setCopied(false)
          onClose()
        }
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t('handover.title')}</DialogTitle>
          <DialogDescription>{t('handover.description')}</DialogDescription>
        </DialogHeader>
        {handover && (
          <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-2 rounded-md bg-muted p-4">
            <dt className="text-sm text-muted-foreground">{t('handover.login')}</dt>
            <dd className="font-mono text-base">{handover.login}</dd>
            <dt className="text-sm text-muted-foreground">{t('handover.password')}</dt>
            <dd className="font-mono text-base tracking-wider">{handover.password}</dd>
          </dl>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => void copy()}>
            {copied ? tc('actions.copied') : tc('actions.copy')}
          </Button>
          <Button
            onClick={() => {
              setCopied(false)
              onClose()
            }}
          >
            {t('handover.done')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
