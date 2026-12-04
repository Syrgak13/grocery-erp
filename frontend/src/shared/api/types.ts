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

export type Unit = NonNullable<Schemas['ProductStaffView']['unit']>
export const UNITS: readonly Unit[] = ['PCS', 'KG', 'L']
export type CategoryRef = Present<Schemas['CategoryRef']>
export type BarcodeView = Present<Schemas['BarcodeView']>
type ProductBase<T> = Present<Omit<T, 'category' | 'shelfLifeDays' | 'barcodes'>> & {
  category: CategoryRef | null
  shelfLifeDays: number | null
  barcodes: BarcodeView[]
}
export type ProductStaffView = ProductBase<Schemas['ProductStaffView']>
export type ProductOwnerView = Omit<ProductBase<Schemas['ProductOwnerView']>, 'avgCost' | 'lastPurchasePrice' | 'markupPct'> & {
  avgCost: string | null
  lastPurchasePrice: string | null
  markupPct: string | null
}
export type ProductView = ProductStaffView | ProductOwnerView
export type ProductPage = { items: ProductView[]; page: number; size: number; totalItems: number; totalPages: number }

/** Себестоимость и наценку сервер присылает только владельцу (FR-025): отдельный DTO, а не скрытие. */
export function isOwnerProductView(view: ProductView): view is ProductOwnerView {
  return 'unitLocked' in view
}

export type CategoryView = Present<Omit<Schemas['CategoryView'], 'parentId'>> & { parentId: number | null }
export type PriceChangeView = Present<Omit<Schemas['PriceChangeView'], 'oldPrice'>> & { oldPrice: string | null }
export type ProductRequest = Schemas['ProductRequest']
export type UpdateProductRequest = Schemas['UpdateProductRequest']

type Nullable<T, K extends keyof T> = Present<Omit<T, K>> & { [P in K]-?: Exclude<T[P], undefined> | null }

export type SupplierOwnerView = Nullable<Schemas['SupplierOwnerView'], 'contactPerson' | 'phone' | 'note' | 'leadTimeDays' | 'orderCycleDays'>
export type SupplierStaffView = Present<Schemas['SupplierStaffView']>
export type SupplierView = SupplierOwnerView | SupplierStaffView
export type SupplierSaveResponse = { supplier: SupplierOwnerView; duplicateName: boolean }
export type SupplierRequest = Schemas['SupplierRequest']

/** Контакты и сроки поставщика видит только OWNER (FR-047, AC-SUP-04). */
export function isOwnerSupplierView(view: SupplierView): view is SupplierOwnerView {
  return 'active' in view
}

export type PurchaseStatus = 'DRAFT' | 'POSTED' | 'CANCELLED'
export type PurchaseLineView = Nullable<
  Schemas['PurchaseLineView'],
  'expiryDate' | 'productionDate' | 'batchId' | 'batchNumber'
> & { unit: Unit }
export type PurchaseView = Omit<
  Nullable<Schemas['PurchaseView'], 'number' | 'supplier' | 'invoiceNumber' | 'invoiceDate' | 'businessDate' | 'postedAt' | 'cancelledAt'>,
  'status' | 'lines' | 'supplier'
> & { status: PurchaseStatus; lines: PurchaseLineView[]; supplier: { id: number; name: string } | null }
export type PurchaseListItem = Omit<
  Nullable<Schemas['PurchaseListItem'], 'number' | 'supplierName' | 'invoiceNumber' | 'invoiceDate' | 'postedAt'>,
  'status'
> & { status: PurchaseStatus }
export type PurchasePage = { items: PurchaseListItem[]; page: number; size: number; totalItems: number; totalPages: number }
export type PurchaseRequest = Schemas['PurchaseRequest']
export type PostPurchaseRequest = Schemas['PostPurchaseRequest']

export type BatchStatus = 'ACTIVE' | 'DEPLETED' | 'BLOCKED'
export type BatchStaffView = Omit<Nullable<Schemas['BatchStaffView'], 'expiryDate' | 'productionDate'>, 'status'> & { status: BatchStatus }
export type BatchOwnerView = Omit<Nullable<Schemas['BatchOwnerView'], 'expiryDate' | 'productionDate'>, 'status'> & { status: BatchStatus }
export type BatchView = BatchStaffView | BatchOwnerView

/** Закупочную цену партии видит только OWNER (AC-BATCH-06). */
export function isOwnerBatchView(view: BatchView): view is BatchOwnerView {
  return 'unitCost' in view
}

export type MovementType =
  | 'RECEIPT'
  | 'RECEIPT_REVERSAL'
  | 'SALE'
  | 'CUSTOMER_RETURN'
  | 'WRITE_OFF'
  | 'WRITE_OFF_REVERSAL'
  | 'ADJUSTMENT_PLUS'
  | 'ADJUSTMENT_MINUS'
export type MovementStaffView = Omit<Nullable<Schemas['MovementStaffView'], 'batchNumber'>, 'type'> & { type: MovementType }
export type MovementOwnerView = Omit<Nullable<Schemas['MovementOwnerView'], 'batchNumber'>, 'type'> & { type: MovementType }
export type MovementView = MovementStaffView | MovementOwnerView
export type MovementPage = { items: MovementView[]; page: number; size: number; totalItems: number; totalPages: number }

/** Стоимость движения видит только OWNER (FR-074, AC-INV-03). */
export function isOwnerMovementView(view: MovementView): view is MovementOwnerView {
  return 'costAmount' in view
}
