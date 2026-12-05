import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Pencil, Plus } from 'lucide-react'
import { useId, useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { isOwnerSupplierView, type SupplierOwnerView, type SupplierRequest, type SupplierSaveResponse } from '@/shared/api/types'
import { msg } from '@/shared/forms/messages'
import { applyServerErrors } from '@/shared/forms/serverErrors'
import { Alert } from '@/shared/ui/alert'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogTitle,
} from '@/shared/ui/alert-dialog'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Switch } from '@/shared/ui/switch'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { supplierKeys, suppliersQuery } from './suppliersApi'

type Editing = { mode: 'create' } | { mode: 'edit'; supplier: SupplierOwnerView }

/** P05. Поставщики (FR-041–FR-043, FR-042): только OWNER; архив вместо удаления. */
export function SuppliersPage() {
  const { t } = useTranslation('suppliers')
  const { t: tc } = useTranslation()
  const archivedId = useId()
  const [showArchived, setShowArchived] = useState(false)
  const list = useQuery(suppliersQuery(showArchived))
  const [editing, setEditing] = useState<Editing | null>(null)
  const [archiving, setArchiving] = useState<SupplierOwnerView | null>(null)
  const queryClient = useQueryClient()
  const suppliers = (list.data ?? []).filter(isOwnerSupplierView)

  const status = useMutation({
    mutationFn: (supplier: SupplierOwnerView) =>
      call<SupplierOwnerView>(
        supplier.active
          ? api.POST('/api/v1/suppliers/{id}/archive', { params: { path: { id: supplier.id } } })
          : api.POST('/api/v1/suppliers/{id}/restore', { params: { path: { id: supplier.id } } }),
      ),
    onSuccess: (updated) => {
      void queryClient.invalidateQueries({ queryKey: supplierKeys.all })
      toast.success(updated.active ? t('restored') : t('archived'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('title')}
        description={t('description')}
        actions={
          <Button onClick={() => setEditing({ mode: 'create' })}>
            <Plus aria-hidden="true" />
            {t('add')}
          </Button>
        }
      />
      <div className="flex items-center gap-2">
        <Switch id={archivedId} checked={showArchived} onCheckedChange={setShowArchived} />
        <Label htmlFor={archivedId}>{t('showArchived')}</Label>
      </div>
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {list.data && suppliers.length === 0 && <Alert variant="info">{t('empty')}</Alert>}
      {suppliers.length > 0 && (
        <Card className="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t('columns.name')}</TableHead>
                <TableHead>{t('columns.contact')}</TableHead>
                <TableHead>{t('columns.leadTime')}</TableHead>
                <TableHead>{t('columns.orderCycle')}</TableHead>
                <TableHead>
                  <span className="sr-only">{t('columns.status')}</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {suppliers.map((supplier) => (
                <TableRow key={supplier.id}>
                  <TableCell className="font-medium">
                    <Link className="text-primary underline-offset-4 hover:underline" to={`/suppliers/${supplier.id}`}>
                      {supplier.name}
                    </Link>
                    {!supplier.active && <Badge className="ml-2">{t('archivedBadge')}</Badge>}
                  </TableCell>
                  <TableCell>
                    {[supplier.contactPerson, supplier.phone].filter(Boolean).join(', ') || tc('dash')}
                  </TableCell>
                  <TableCell>{supplier.leadTimeDays !== null ? t('days', { count: supplier.leadTimeDays }) : tc('dash')}</TableCell>
                  <TableCell>{supplier.orderCycleDays !== null ? t('days', { count: supplier.orderCycleDays }) : tc('dash')}</TableCell>
                  <TableCell>
                    <div className="flex flex-wrap items-center justify-end gap-1">
                      {supplier.active && (
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={t('edit', { name: supplier.name })}
                          onClick={() => setEditing({ mode: 'edit', supplier })}
                        >
                          <Pencil aria-hidden="true" />
                        </Button>
                      )}
                      {supplier.active ? (
                        <Button variant="outline" size="sm" onClick={() => setArchiving(supplier)}>
                          {t('archive')}
                        </Button>
                      ) : (
                        <Button variant="outline" size="sm" disabled={status.isPending} onClick={() => status.mutate(supplier)}>
                          {t('restore')}
                        </Button>
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {editing && (
        <SupplierDialog key={editing.mode === 'edit' ? editing.supplier.id : 'new'} editing={editing} onClose={() => setEditing(null)} />
      )}
      <AlertDialog open={archiving !== null} onOpenChange={(open) => !open && setArchiving(null)}>
        <AlertDialogContent>
          <AlertDialogTitle>{t('archiveTitle', { name: archiving?.name ?? '' })}</AlertDialogTitle>
          <AlertDialogDescription>{t('archiveDescription')}</AlertDialogDescription>
          <AlertDialogFooter>
            <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => archiving && status.mutate(archiving)}>{t('archive')}</AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}

const days = (min: number, max: number) =>
  z
    .string()
    .trim()
    .refine((value) => value === '' || (/^\d{1,2}$/.test(value) && Number(value) >= min && Number(value) <= max), {
      message: msg.range,
    })

const schema = z.object({
  name: z.string().trim().min(1, { message: msg.required }).max(120, { message: msg.range }),
  contactPerson: z.string().trim().max(120, { message: msg.range }),
  phone: z.string().trim().max(40, { message: msg.range }),
  note: z.string().trim().max(1000, { message: msg.range }),
  leadTimeDays: days(0, 60),
  orderCycleDays: days(1, 30),
})
type Values = z.infer<typeof schema>
const FIELDS = ['name', 'contactPerson', 'phone', 'note', 'leadTimeDays', 'orderCycleDays'] as const

function toRequest(values: Values): SupplierRequest {
  return {
    name: values.name,
    ...(values.contactPerson ? { contactPerson: values.contactPerson } : {}),
    ...(values.phone ? { phone: values.phone } : {}),
    ...(values.note ? { note: values.note } : {}),
    ...(values.leadTimeDays ? { leadTimeDays: Number(values.leadTimeDays) } : {}),
    ...(values.orderCycleDays ? { orderCycleDays: Number(values.orderCycleDays) } : {}),
  }
}

function SupplierDialog({ editing, onClose }: { editing: Editing; onClose: () => void }) {
  const { t } = useTranslation('suppliers')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const current = editing.mode === 'edit' ? editing.supplier : null
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      name: current?.name ?? '',
      contactPerson: current?.contactPerson ?? '',
      phone: current?.phone ?? '',
      note: current?.note ?? '',
      leadTimeDays: current?.leadTimeDays?.toString() ?? '',
      orderCycleDays: current?.orderCycleDays?.toString() ?? '',
    },
  })
  const save = useMutation({
    mutationFn: (values: Values) =>
      current
        ? call<SupplierSaveResponse>(
            api.PUT('/api/v1/suppliers/{id}', {
              params: { path: { id: current.id } },
              body: { ...toRequest(values), version: current.version },
            }),
          )
        : call<SupplierSaveResponse>(api.POST('/api/v1/suppliers', { body: toRequest(values) })),
    onSuccess: (response) => {
      void queryClient.invalidateQueries({ queryKey: supplierKeys.all })
      toast.success(t('saved'))
      if (response.duplicateName) toast.info(t('duplicateName'))
      onClose()
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, FIELDS),
  })
  const problem = save.error ? problemOf(save.error) : null
  const errors = form.formState.errors
  const optional = t('form.optional')

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{current ? t('form.editTitle') : t('form.createTitle')}</DialogTitle>
        </DialogHeader>
        <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => save.mutate(values))}>
          {problem && !(problem.errors ?? []).some((e) => (FIELDS as readonly string[]).includes(e.field)) && (
            <Alert variant="danger">{problemText(problem)}</Alert>
          )}
          <FormField label={t('form.name')} error={errors.name?.message}>
            <Input autoComplete="off" maxLength={120} {...form.register('name')} />
          </FormField>
          <div className="grid gap-4 sm:grid-cols-2">
            <FormField label={t('form.contactPerson')} optional={optional} error={errors.contactPerson?.message}>
              <Input autoComplete="off" maxLength={120} {...form.register('contactPerson')} />
            </FormField>
            <FormField label={t('form.phone')} optional={optional} error={errors.phone?.message}>
              <Input type="tel" autoComplete="off" maxLength={40} {...form.register('phone')} />
            </FormField>
            <FormField label={t('form.leadTimeDays')} optional={optional} hint={t('form.leadTimeHint')} error={errors.leadTimeDays?.message}>
              <Input inputMode="numeric" autoComplete="off" maxLength={2} {...form.register('leadTimeDays')} />
            </FormField>
            <FormField
              label={t('form.orderCycleDays')}
              optional={optional}
              hint={t('form.orderCycleHint')}
              error={errors.orderCycleDays?.message}
            >
              <Input inputMode="numeric" autoComplete="off" maxLength={2} {...form.register('orderCycleDays')} />
            </FormField>
          </div>
          <FormField label={t('form.note')} optional={optional} error={errors.note?.message}>
            <Input autoComplete="off" maxLength={1000} {...form.register('note')} />
          </FormField>
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? tc('actions.saving') : tc('actions.save')}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}
