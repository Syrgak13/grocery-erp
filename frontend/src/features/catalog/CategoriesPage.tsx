import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Archive, Pencil, Plus } from 'lucide-react'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { z } from 'zod'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import type { CategoryView } from '@/shared/api/types'
import { useAccess } from '@/shared/auth/useAuth'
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
import { Button } from '@/shared/ui/button'
import { Card } from '@/shared/ui/card'
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/shared/ui/dialog'
import { FormField } from '@/shared/ui/form-field'
import { Input } from '@/shared/ui/input'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'
import { catalogKeys, categoriesQuery } from './catalogApi'
import { buildCategoryTree } from './categoryTree'
import { categoryNameSchema } from './productSchema'

/** Что редактирует диалог: новая корневая, новая подкатегория или переименование. */
type Editing = { mode: 'create'; parent: CategoryView | null } | { mode: 'rename'; category: CategoryView }

/** P04. Категории (FR-031, FR-032): дерево двух уровней; изменение — только OWNER. */
export function CategoriesPage() {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  const { isOwner } = useAccess()
  const list = useQuery(categoriesQuery)
  const [editing, setEditing] = useState<Editing | null>(null)
  const [archiving, setArchiving] = useState<CategoryView | null>(null)
  const queryClient = useQueryClient()

  const archive = useMutation({
    mutationFn: (category: CategoryView) =>
      call<unknown>(api.POST('/api/v1/categories/{id}/archive', { params: { path: { id: category.id } } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: catalogKeys.categories })
      toast.success(t('categories.archived'))
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  const tree = buildCategoryTree(list.data ?? [])
  const rows = tree.flatMap(({ category, children }) => [
    { category, child: false },
    ...children.map((child) => ({ category: child, child: true })),
  ])

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('categories.title')}
        actions={
          isOwner && (
            <Button onClick={() => setEditing({ mode: 'create', parent: null })}>
              <Plus aria-hidden="true" />
              {t('categories.add')}
            </Button>
          )
        }
      />
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('categories.loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {list.data && rows.length === 0 && <Alert variant="info">{t('categories.empty')}</Alert>}
      {rows.length > 0 && (
        <Card>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>{t('categories.name')}</TableHead>
                <TableHead>
                  <span className="sr-only">{t('categories.products')}</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map(({ category, child }) => (
                <TableRow key={category.id}>
                  <TableCell className={child ? 'pl-10' : 'font-medium'}>{category.name}</TableCell>
                  <TableCell>
                    <div className="flex flex-wrap items-center justify-end gap-1">
                      <Button asChild variant="link" size="sm">
                        <Link to={`/catalog/products?categoryId=${category.id}`} aria-label={t('categories.productsOf', { name: category.name })}>
                          {t('categories.products')}
                        </Link>
                      </Button>
                      {isOwner && !child && (
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={t('categories.addChild', { name: category.name })}
                          onClick={() => setEditing({ mode: 'create', parent: category })}
                        >
                          <Plus aria-hidden="true" />
                        </Button>
                      )}
                      {isOwner && (
                        <>
                          <Button
                            variant="ghost"
                            size="icon"
                            aria-label={t('categories.rename', { name: category.name })}
                            onClick={() => setEditing({ mode: 'rename', category })}
                          >
                            <Pencil aria-hidden="true" />
                          </Button>
                          <Button
                            variant="ghost"
                            size="icon"
                            aria-label={t('categories.archive', { name: category.name })}
                            onClick={() => setArchiving(category)}
                          >
                            <Archive aria-hidden="true" />
                          </Button>
                        </>
                      )}
                    </div>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {editing && <CategoryDialog key={editing.mode === 'rename' ? editing.category.id : 'new'} editing={editing} onClose={() => setEditing(null)} />}
      <AlertDialog open={archiving !== null} onOpenChange={(open) => !open && setArchiving(null)}>
        <AlertDialogContent>
          <AlertDialogTitle>{t('categories.archiveTitle', { name: archiving?.name ?? '' })}</AlertDialogTitle>
          <AlertDialogDescription>{t('categories.archiveDescription')}</AlertDialogDescription>
          <AlertDialogFooter>
            <AlertDialogCancel>{tc('actions.cancel')}</AlertDialogCancel>
            <AlertDialogAction onClick={() => archiving && archive.mutate(archiving)}>
              {t('categories.archive', { name: archiving?.name ?? '' })}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}

const schema = z.object({ name: categoryNameSchema })
type Values = z.infer<typeof schema>

function CategoryDialog({ editing, onClose }: { editing: Editing; onClose: () => void }) {
  const { t } = useTranslation('catalog')
  const { t: tc } = useTranslation()
  const queryClient = useQueryClient()
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { name: editing.mode === 'rename' ? editing.category.name : '' },
  })
  const save = useMutation({
    mutationFn: (values: Values) =>
      editing.mode === 'rename'
        ? call<CategoryView>(
            api.PUT('/api/v1/categories/{id}', {
              params: { path: { id: editing.category.id } },
              body: {
                name: values.name,
                ...(editing.category.parentId !== null ? { parentId: editing.category.parentId } : {}),
                version: editing.category.version,
              },
            }),
          )
        : call<CategoryView>(
            api.POST('/api/v1/categories', {
              body: { name: values.name, ...(editing.parent ? { parentId: editing.parent.id } : {}) },
            }),
          ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: catalogKeys.categories })
      toast.success(t('categories.saved'))
      onClose()
    },
    onError: (error) => applyServerErrors(problemOf(error), form.setError, ['name']),
  })
  const problem = save.error ? problemOf(save.error) : null
  const title =
    editing.mode === 'rename'
      ? t('categories.renameTitle')
      : editing.parent
        ? t('categories.createChildTitle', { name: editing.parent.name })
        : t('categories.createTitle')

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
        </DialogHeader>
        <form className="flex flex-col gap-4" noValidate onSubmit={form.handleSubmit((values) => save.mutate(values))}>
          {problem && !(problem.errors ?? []).some((e) => e.field === 'name') && <Alert variant="danger">{problemText(problem)}</Alert>}
          <FormField label={t('categories.name')} error={form.formState.errors.name?.message}>
            <Input autoComplete="off" maxLength={80} {...form.register('name')} />
          </FormField>
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? tc('actions.saving') : tc('actions.save')}
          </Button>
        </form>
      </DialogContent>
    </Dialog>
  )
}
