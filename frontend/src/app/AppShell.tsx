import {
  CalendarClock,
  ArrowLeftRight,
  ChartColumn,
  ClipboardCheck,
  ClipboardList,
  CircleUser,
  FolderTree,
  LayoutDashboard,
  LogOut,
  MonitorSmartphone,
  Package,
  PackageMinus,
  PackagePlus,
  ScrollText,
  Settings,
  ReceiptText,
  ShoppingBasket,
  ShoppingCart,
  Truck,
  Undo2,
  Users,
  Wallet,
} from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Link, NavLink, Outlet } from 'react-router'
import { useAccess, useAuth } from '@/shared/auth/useAuth'
import { cn } from '@/shared/lib/cn'
import { formatBusinessDate } from '@/shared/lib/dates'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogTitle,
  AlertDialogTrigger,
} from '@/shared/ui/alert-dialog'
import { Button } from '@/shared/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/shared/ui/dropdown-menu'

interface NavItem {
  to: string
  label: string
  icon: typeof LayoutDashboard
}

/** Группа пунктов меню; подпись группы видна только в боковой колонке. */
interface NavGroup {
  label?: string
  items: NavItem[]
}

/**
 * Оболочка приложения (UI_UX §3): боковое меню по роли, шапка с магазином, бизнес-датой и меню профиля.
 * Меню показывает только разделы, доступные роли (FR-010); сервер всё равно проверяет каждый запрос.
 */
export function AppShell() {
  const { t } = useTranslation()
  const { user, logout } = useAuth()
  const { isOwner, can } = useAccess()
  if (!user) return null

  const owner: NavGroup[] = [
    {
      items: [
        { to: '/dashboard', label: t('nav.dashboard'), icon: LayoutDashboard },
        { to: '/pos', label: t('nav.pos'), icon: ShoppingCart },
      ],
    },
    {
      label: t('nav.groups.trade'),
      items: [
        { to: '/sales', label: t('nav.sales'), icon: ReceiptText },
        { to: '/returns', label: t('nav.returns'), icon: Undo2 },
      ],
    },
    {
      label: t('nav.groups.stock'),
      items: [
        { to: '/catalog/products', label: t('nav.products'), icon: Package },
        { to: '/catalog/categories', label: t('nav.categories'), icon: FolderTree },
        { to: '/expiry', label: t('nav.expiry'), icon: CalendarClock },
        { to: '/write-offs', label: t('nav.writeOffs'), icon: PackageMinus },
        { to: '/stock-counts', label: t('nav.counts'), icon: ClipboardList },
        { to: '/movements', label: t('nav.movements'), icon: ArrowLeftRight },
      ],
    },
    {
      label: t('nav.groups.supply'),
      items: [
        { to: '/purchases', label: t('nav.purchases'), icon: PackagePlus },
        { to: '/suppliers', label: t('nav.suppliers'), icon: Truck },
        { to: '/replenishment', label: t('nav.replenishment'), icon: ShoppingBasket },
        { to: '/purchase-orders', label: t('nav.orders'), icon: ClipboardCheck },
      ],
    },
    {
      label: t('nav.groups.money'),
      items: [
        { to: '/expenses', label: t('nav.expenses'), icon: Wallet },
        { to: '/reports', label: t('nav.reports'), icon: ChartColumn },
      ],
    },
    {
      label: t('nav.groups.admin'),
      items: [
        { to: '/audit-log', label: t('nav.audit'), icon: ScrollText },
        { to: '/staff', label: t('nav.staff'), icon: Users },
        { to: '/settings', label: t('nav.settings'), icon: Settings },
      ],
    },
  ]
  const staff: NavGroup[] = [
    {
      items: [
        { to: '/pos', label: t('nav.pos'), icon: ShoppingCart },
        { to: '/sales', label: t('nav.sales'), icon: ReceiptText },
        { to: '/returns', label: t('nav.returns'), icon: Undo2 },
        { to: '/dashboard', label: t('nav.today'), icon: MonitorSmartphone },
      ],
    },
    {
      label: t('nav.groups.stock'),
      items: [
        { to: '/catalog/products', label: t('nav.products'), icon: Package },
        { to: '/expiry', label: t('nav.expiry'), icon: CalendarClock },
        ...(can('purchase.receive') ? [{ to: '/purchases', label: t('nav.purchases'), icon: PackagePlus }] : []),
        ...(can('purchase.receive') ? [{ to: '/purchase-orders', label: t('nav.expectedDeliveries'), icon: ClipboardCheck }] : []),
        ...(can('stock.writeoff') ? [{ to: '/write-offs', label: t('nav.writeOffs'), icon: PackageMinus }] : []),
        ...(can('stock.count') ? [{ to: '/stock-counts', label: t('nav.counts'), icon: ClipboardList }] : []),
        { to: '/movements', label: t('nav.movements'), icon: ArrowLeftRight },
      ],
    },
    { items: [{ to: '/settings', label: t('nav.settings'), icon: Settings }] },
  ]
  const groups = isOwner ? owner : staff

  const navLink = ({ isActive }: { isActive: boolean }) =>
    cn(
      'flex items-center gap-2.5 whitespace-nowrap rounded-xl px-3 py-2 text-sm font-semibold',
      isActive ? 'bg-accent text-accent-foreground' : 'text-sidebar-foreground hover:bg-sidebar-hover hover:text-white',
    )

  return (
    <div className="flex min-h-screen flex-col">
      <a href="#main" className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-50 focus:rounded-md focus:bg-card focus:px-3 focus:py-2">
        {t('shell.skipToContent')}
      </a>
      {/* На широком экране логотип стоит над тёмным меню и продолжает его колонку */}
      <header className="sticky top-0 z-40 flex h-16 items-center justify-between gap-4 border-b bg-card pr-4 md:border-b-0 md:bg-background md:pr-8">
        <div className="flex h-full min-w-0 items-center gap-3">
          <Link
            to="/"
            className="flex h-full shrink-0 items-center gap-2.5 pl-4 text-lg font-extrabold tracking-tight text-foreground md:w-60 md:bg-sidebar md:px-5 md:text-white"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-accent text-accent-foreground" aria-hidden="true">
              <ShoppingBasket className="size-5" />
            </span>
            {t('app.name')}
          </Link>
          <span className="truncate text-sm font-semibold text-muted-foreground md:pl-5">{user.store.name}</span>
        </div>
        <div className="flex items-center gap-3">
          <span className="hidden rounded-full border bg-card px-3 py-1.5 text-sm text-muted-foreground sm:inline">
            {t('shell.businessDate', { date: formatBusinessDate(user.businessDate) })}
          </span>
          <ProfileMenu fullName={user.fullName} role={t(`roles.${user.role}`)} onLogout={() => void logout()} onLogoutAll={() => void logout(true)} />
        </div>
      </header>
      <div className="flex flex-1 flex-col md:flex-row">
        <nav aria-label={t('nav.label')} className="bg-sidebar md:w-60 md:shrink-0">
          <div className="flex gap-1 overflow-x-auto p-2 md:sticky md:top-16 md:max-h-[calc(100vh-4rem)] md:flex-col md:gap-4 md:overflow-y-auto md:px-3 md:pb-6 md:pt-2">
            {groups.map((group) => (
              <div key={group.items[0]?.to} className="flex gap-1 md:flex-col">
                {group.label && (
                  <p className="hidden px-3 pb-1 text-xs font-bold uppercase tracking-wider text-sidebar-foreground md:block">{group.label}</p>
                )}
                <ul className="flex gap-1 md:flex-col" aria-label={group.label}>
                  {group.items.map((item) => (
                    <li key={item.to}>
                      <NavLink to={item.to} className={navLink}>
                        <item.icon className="size-4" aria-hidden="true" />
                        {item.label}
                      </NavLink>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </nav>
        <main id="main" tabIndex={-1} className="min-w-0 flex-1 p-4 md:p-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}

function ProfileMenu({ fullName, role, onLogout, onLogoutAll }: { fullName: string; role: string; onLogout: () => void; onLogoutAll: () => void }) {
  const { t } = useTranslation()
  return (
    <AlertDialog>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button variant="ghost" size="sm" className="rounded-full border bg-card px-3" aria-label={t('shell.profileMenu', { name: fullName })}>
            <CircleUser aria-hidden="true" />
            <span className="hidden max-w-40 truncate sm:inline">{fullName}</span>
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuLabel>
            <span className="block font-medium">{fullName}</span>
            <span className="block text-xs text-muted-foreground">{role}</span>
          </DropdownMenuLabel>
          <DropdownMenuSeparator />
          <DropdownMenuItem asChild>
            <Link to="/profile">
              <CircleUser aria-hidden="true" />
              {t('shell.profile')}
            </Link>
          </DropdownMenuItem>
          <DropdownMenuItem onSelect={onLogout}>
            <LogOut aria-hidden="true" />
            {t('shell.logout')}
          </DropdownMenuItem>
          <AlertDialogTrigger asChild>
            <DropdownMenuItem>
              <LogOut aria-hidden="true" />
              {t('shell.logoutAll')}
            </DropdownMenuItem>
          </AlertDialogTrigger>
        </DropdownMenuContent>
      </DropdownMenu>
      <AlertDialogContent>
        <AlertDialogTitle>{t('shell.logoutAllTitle')}</AlertDialogTitle>
        <AlertDialogDescription>{t('shell.logoutAllDescription')}</AlertDialogDescription>
        <AlertDialogFooter>
          <AlertDialogCancel>{t('actions.cancel')}</AlertDialogCancel>
          <AlertDialogAction destructive onClick={onLogoutAll}>
            {t('shell.logoutAllConfirm')}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
