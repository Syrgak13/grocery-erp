import type { components } from './schema'

/**
 * Короткие имена схем API (docs/api/openapi.json → schema.d.ts, `npm run gen:api`).
 *
 * springdoc помечает обязательными только поля запросов (по Bean Validation); в ответах все поля
 * выглядят необязательными, хотя сервер их всегда присылает (это проверяют интеграционные тесты).
 * Поэтому ответы описаны здесь точнее: поле, которое может отсутствовать, явно помечено `| null`.
 */
export type Schemas = components['schemas']

type Present<T> = { [K in keyof T]-?: Exclude<T[K], undefined> }

export type Role = NonNullable<Schemas['MeResponse']['role']>
export type PermissionCode = NonNullable<Schemas['MeResponse']['permissions']>[number]

export const PERMISSION_CODES: readonly PermissionCode[] = ['purchase.receive', 'stock.count', 'stock.writeoff']

export type StoreRef = Present<Schemas['StoreRef']>
export type Me = Present<Omit<Schemas['MeResponse'], 'store'>> & { store: StoreRef }
export type LoginResponse = { accessToken: string; expiresIn: number; user: Me }

export type StaffView = Present<Omit<Schemas['StaffView'], 'lastLoginAt'>> & { lastLoginAt: string | null }
export type StaffList = { items: StaffView[]; activeCount: number; activeLimit: number }

export type StoreOwnerView = Present<Omit<Schemas['StoreOwnerView'], 'address' | 'phone'>> & {
  address: string | null
  phone: string | null
}
export type StoreStaffView = Present<Omit<Schemas['StoreStaffView'], 'address'>> & { address: string | null }
export type StoreView = StoreOwnerView | StoreStaffView

/** Владелец получает полное представление с версией; сотрудник — урезанное (Р7, CLAUDE.md). */
export function isOwnerStoreView(view: StoreView): view is StoreOwnerView {
  return 'version' in view && typeof view.version === 'number'
}

export type UpdateStoreRequest = Schemas['UpdateStoreRequest']
export type RegisterStoreRequest = Schemas['RegisterStoreRequest']
export type CreateStaffRequest = Schemas['CreateStaffRequest']
