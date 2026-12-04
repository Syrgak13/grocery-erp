import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { problemOf } from '@/shared/api/call'
import { problemText } from '@/shared/api/problem'
import { PERMISSION_CODES, type StaffView } from '@/shared/api/types'
import { Alert } from '@/shared/ui/alert'
import { Badge } from '@/shared/ui/badge'
import { Button } from '@/shared/ui/button'
import { Card, CardContent } from '@/shared/ui/card'
import { PageHeader } from '@/shared/ui/page-header'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/shared/ui/table'
import { CreateStaffSheet } from './CreateStaffSheet'
import { HandoverDialog, type Handover } from './HandoverDialog'
import { StaffStatusBadge } from './StaffStatusBadge'
import { formatLastLogin } from './staffFormat'
import { staffListQuery } from './staffApi'

/** P21. Сотрудники (FR-013–FR-018): только OWNER — маршрут закрыт и на сервере, и в интерфейсе. */
export function StaffListPage() {
  const { t } = useTranslation('staff')
  const { t: tc } = useTranslation()
  const list = useQuery(staffListQuery)
  const [createOpen, setCreateOpen] = useState(false)
  const [handover, setHandover] = useState<Handover | null>(null)

  const data = list.data
  const limitReached = data ? data.activeCount >= data.activeLimit : false
  const staffOnly = data?.items.filter((user) => user.role === 'STAFF') ?? []

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title={t('title')}
        description={data ? t('counter', { count: data.activeCount, limit: data.activeLimit }) : undefined}
        actions={
          <Button onClick={() => setCreateOpen(true)} disabled={!data || limitReached}>
            <Plus aria-hidden="true" />
            {t('add')}
          </Button>
        }
      />
      {limitReached && data && <Alert variant="warning">{problemText({ status: 422, code: 'USER_LIMIT_REACHED', params: { limit: data.activeLimit } })}</Alert>}
      {list.isPending && <p className="text-muted-foreground">{tc('loading')}</p>}
      {list.isError && (
        <Alert variant="danger">
          {t('loadFailed')} {problemText(problemOf(list.error))}
        </Alert>
      )}
      {data && (
        <>
          {staffOnly.length === 0 && <Alert variant="info">{t('empty')}</Alert>}
          <Card className="hidden md:block">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t('columns.fullName')}</TableHead>
                  <TableHead>{t('columns.login')}</TableHead>
                  <TableHead>{t('columns.role')}</TableHead>
                  <TableHead>{t('columns.permissions')}</TableHead>
                  <TableHead>{t('columns.lastLogin')}</TableHead>
                  <TableHead>{t('columns.status')}</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((user) => (
                  <TableRow key={user.id}>
                    <TableCell className="font-medium">
                      <Link className="text-primary underline-offset-4 hover:underline" to={`/staff/${user.id}`}>
                        {user.fullName}
                      </Link>
                    </TableCell>
                    <TableCell className="font-mono">{user.login}</TableCell>
                    <TableCell>{tc(`roles.${user.role}`)}</TableCell>
                    <TableCell>
                      <PermissionBadges user={user} />
                    </TableCell>
                    <TableCell className="tabular-nums">{formatLastLogin(user.lastLoginAt, tc('dash'))}</TableCell>
                    <TableCell>
                      <StaffStatusBadge user={user} />
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Card>
          <ul className="flex flex-col gap-2 md:hidden">
            {data.items.map((user) => (
              <li key={user.id}>
                <Card>
                  <CardContent className="flex flex-col gap-1 pt-4">
                    <Link className="font-medium text-primary" to={`/staff/${user.id}`}>
                      {user.fullName}
                    </Link>
                    <span className="font-mono text-sm">{user.login}</span>
                    <span className="text-sm text-muted-foreground">
                      {tc(`roles.${user.role}`)} · {formatLastLogin(user.lastLoginAt, tc('dash'))}
                    </span>
                    <div className="flex flex-wrap gap-1">
                      <StaffStatusBadge user={user} />
                      <PermissionBadges user={user} />
                    </div>
                  </CardContent>
                </Card>
              </li>
            ))}
          </ul>
        </>
      )}
      <CreateStaffSheet open={createOpen} onOpenChange={setCreateOpen} onCreated={setHandover} />
      <HandoverDialog handover={handover} onClose={() => setHandover(null)} />
    </div>
  )
}

function PermissionBadges({ user }: { user: StaffView }) {
  const { t: tc } = useTranslation()
  if (user.role === 'OWNER') return null
  const granted = PERMISSION_CODES.filter((code) => user.permissions.includes(code))
  return (
    <span className="flex flex-wrap gap-1">
      {granted.map((code) => (
        <Badge key={code} variant="info">
          {tc(`permissions.${code}.title`)}
        </Badge>
      ))}
    </span>
  )
}
