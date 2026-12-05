import type {
  BatchOwnerView,
  CategoryView,
  LoginResponse,
  Me,
  ProductOwnerView,
  ProductPage,
  ProductStaffView,
  ProductView,
  PurchaseLineView,
  PurchaseView,
  StaffList,
  StaffView,
  SupplierOwnerView,
} from '@/shared/api/types'

export const API = `${window.location.origin}/api/v1`

export function me(overrides: Partial<Me> = {}): Me {
  return {
    id: 1,
    login: 'owner',
    fullName: 'Айгуль Токтосунова',
    role: 'OWNER',
    permissions: [],
    mustChangePassword: false,
    store: { id: 10, name: 'Магазин «Береке»', currency: 'KGS', timeZone: 'Asia/Bishkek' },
    businessDate: '2026-12-02',
    ...overrides,
  }
}

export function session(user: Me = me(), token = 'access-1'): LoginResponse {
  return { accessToken: token, expiresIn: 900, user }
}

export function staffMember(overrides: Partial<StaffView> = {}): StaffView {
  return {
    id: 2,
    fullName: 'Бакыт Асанов',
    login: 'bakyt',
    role: 'STAFF',
    active: true,
    permissions: [],
    lastLoginAt: '2026-11-26T02:15:00Z',
    mustChangePassword: false,
    createdAt: '2026-11-20T04:00:00Z',
    ...overrides,
  }
}

export function staffList(items: StaffView[], activeLimit = 10): StaffList {
  return { items, activeCount: items.filter((item) => item.active).length, activeLimit }
}

export function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return { type: `/problems/${code.toLowerCase()}`, title: code, status, code, requestId: 'req-1', ...extra }
}

export function product(overrides: Partial<ProductOwnerView> = {}): ProductOwnerView {
  return {
    id: 101,
    code: 1,
    name: 'Кефир 1 л',
    category: { id: 5, name: 'Молочные' },
    unit: 'PCS',
    retailPrice: '95.00',
    trackExpiry: true,
    shelfLifeDays: 7,
    barcodes: [{ id: 501, barcode: '4870001234560' }],
    active: true,
    posFavorite: false,
    posSortOrder: null,
    version: 0,
    qtyOnHand: '0.000',
    available: '0.000',
    unitLocked: false,
    avgCost: null,
    lastPurchasePrice: null,
    markupPct: null,
    ...overrides,
  }
}

/** Представление для STAFF: сервер не присылает себестоимость и наценку (FR-025). */
export function staffProduct(overrides: Partial<ProductOwnerView> = {}): ProductStaffView {
  const full: Partial<ProductOwnerView> = product(overrides)
  delete full.avgCost
  delete full.lastPurchasePrice
  delete full.markupPct
  delete full.unitLocked
  return full as ProductStaffView
}

export function productPage(items: ProductView[]): ProductPage {
  return { items, page: 0, size: 20, totalItems: items.length, totalPages: items.length > 0 ? 1 : 0 }
}

export function category(overrides: Partial<CategoryView> = {}): CategoryView {
  return { id: 5, parentId: null, name: 'Молочные', version: 0, ...overrides }
}

export function supplier(overrides: Partial<SupplierOwnerView> = {}): SupplierOwnerView {
  return {
    id: 301,
    name: 'ОсОО «Шоро»',
    contactPerson: 'Айбек',
    phone: '+996555000111',
    note: null,
    leadTimeDays: 2,
    orderCycleDays: 7,
    active: true,
    version: 0,
    ...overrides,
  }
}

export function purchase(overrides: Partial<PurchaseView> = {}): PurchaseView {
  return {
    id: 401,
    number: null,
    status: 'DRAFT',
    supplier: { id: 301, name: 'ОсОО «Шоро»' },
    purchaseOrder: null,
    paymentStatus: null,
    invoiceNumber: null,
    invoiceDate: null,
    businessDate: null,
    totalAmount: '0.00',
    lines: [],
    createdAt: '2026-12-04T04:00:00Z',
    postedAt: null,
    cancelledAt: null,
    version: 0,
    ...overrides,
  }
}

export function purchaseLine(overrides: Partial<PurchaseLineView> = {}): PurchaseLineView {
  return {
    id: 501,
    lineNo: 1,
    productId: 101,
    productName: 'Кефир 1 л',
    unit: 'PCS',
    quantity: '24.000',
    unitCost: '38.5000',
    lineAmount: '924.00',
    expiryDate: '2026-12-14',
    productionDate: null,
    batchId: null,
    batchNumber: null,
    ...overrides,
  }
}

export function batch(overrides: Partial<BatchOwnerView> = {}): BatchOwnerView {
  return {
    id: 601,
    number: 7,
    productId: 101,
    sourceType: 'PURCHASE',
    sourceId: 401,
    receivedAt: '2026-12-04T04:00:00Z',
    expiryDate: '2026-12-14',
    productionDate: null,
    initialQty: '24.000',
    qtyOnHand: '20.000',
    status: 'ACTIVE',
    expired: false,
    markdownPrice: null,
    unitCost: '38.5000',
    ...overrides,
  }
}
