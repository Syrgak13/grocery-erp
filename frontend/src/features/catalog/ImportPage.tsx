import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useId, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { api } from '@/shared/api/client'
import { call, problemOf } from '@/shared/api/call'
import { queryRoots } from '@/shared/api/lookups'
import { problemText, type Problem } from '@/shared/api/problem'
import type { ImportResultView, ImportRowError } from '@/shared/api/types'
import { Alert } from '@/shared/ui/alert'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { Input } from '@/shared/ui/input'
import { Label } from '@/shared/ui/label'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { toast } from '@/shared/ui/toast'

const SHOWN = 200

function rowErrors(problem: Problem): ImportRowError[] {
  const errors = problem.params?.['errors']
  return Array.isArray(errors) ? (errors as ImportRowError[]) : []
}

/** Импорт товаров и начальных остатков из CSV (FR-027, AC-CAT-08): всё или ничего, ошибки по номерам строк. */
export function ImportPage() {
  const { t, i18n } = useTranslation('stock')
  const queryClient = useQueryClient()
  const fileId = useId()
  const [file, setFile] = useState<File | null>(null)
  const [checked, setChecked] = useState<ImportResultView | null>(null)
  const [problem, setProblem] = useState<Problem | null>(null)

  const upload = useMutation({
    mutationFn: (dryRun: boolean) => {
      const form = new FormData()
      form.append('file', file as File)
      return call<ImportResultView>(
        api.POST('/api/v1/products/import', {
          params: { query: { dryRun } },
          body: {},
          bodySerializer: () => form,
        }),
      )
    },
    onMutate: () => {
      setProblem(null)
      setChecked(null)
    },
    onSuccess: (result) => {
      if (result.dryRun) {
        setChecked(result)
        return
      }
      void queryClient.invalidateQueries({ queryKey: queryRoots.products })
      void queryClient.invalidateQueries({ queryKey: queryRoots.inventory })
      toast.success(t('import.done', { products: result.products, openings: result.openingBalances }))
      setFile(null)
    },
    onError: (error) => setProblem(problemOf(error)),
  })

  const template = useMutation({
    mutationFn: async () => {
      const { data, response } = await api.GET('/api/v1/products/import/template', { parseAs: 'blob' })
      if (!response.ok || !data) throw new Error('template')
      return data as Blob
    },
    onSuccess: (blob) => {
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = 'products-template.csv'
      link.click()
      URL.revokeObjectURL(url)
    },
    onError: (error) => toast.error(problemText(problemOf(error))),
  })

  const errors = problem ? rowErrors(problem) : []
  const fieldText = (field: string) => {
    const key = `import.field.${field}`
    return i18n.exists(key, { ns: 'stock' }) ? t(key as 'import.title') : field
  }
  const errorText = (code: string) => {
    const own = `import.codes.${code}`
    return i18n.exists(own, { ns: 'stock' }) ? t(own as 'import.title') : problemText({ status: 422, code })
  }

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('import.title')}
        description={t('import.description')}
        actions={
          <Button variant="outline" disabled={template.isPending} onClick={() => template.mutate()}>
            {t('import.template')}
          </Button>
        }
      />
      <Card>
        <CardContent className="flex flex-col gap-3 pt-4">
          <p className="text-sm text-muted-foreground">{t('import.rules')}</p>
          <div className="flex flex-col gap-1">
            <Label htmlFor={fileId}>{t('import.file')}</Label>
            <Input
              id={fileId}
              type="file"
              accept=".csv,text/csv"
              onChange={(event) => {
                setFile(event.target.files?.[0] ?? null)
                setChecked(null)
                setProblem(null)
              }}
            />
          </div>
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" disabled={!file || upload.isPending} onClick={() => upload.mutate(true)}>
              {t('import.check')}
            </Button>
            <Button disabled={!file || upload.isPending} onClick={() => upload.mutate(false)}>
              {t('import.run')}
            </Button>
          </div>
        </CardContent>
      </Card>
      {checked && <Alert variant="info">{t('import.checked', { products: checked.products, openings: checked.openingBalances })}</Alert>}
      {problem && errors.length === 0 && <Alert variant="danger">{problemText(problem)}</Alert>}
      {errors.length > 0 && (
        <Card>
          <CardContent className="flex flex-col gap-2 pt-4">
            <Alert variant="danger">
              {t('import.errorsTitle', { count: Number(problem?.params?.['errorCount'] ?? errors.length) })}
              {errors.length > SHOWN && ` ${t('import.errorsShown', { shown: SHOWN })}`}
            </Alert>
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('import.columns.row')}</TableHead>
                  <TableHead>{t('import.columns.field')}</TableHead>
                  <TableHead>{t('import.columns.error')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {errors.slice(0, SHOWN).map((error, index) => (
                  <TableRow key={`${error.row}-${error.field}-${index}`}>
                    <TableCell className="tabular-nums">{error.row}</TableCell>
                    <TableCell>
                      {fieldText(error.field)}
                    </TableCell>
                    <TableCell>{errorText(error.code)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </CardContent>
        </Card>
      )}
    </div>
  )
}
