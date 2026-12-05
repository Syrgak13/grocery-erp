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
  'status' | 'lines' | 'supplier' | 'purchaseOrder' | 'paymentStatus'
> & {
  status: PurchaseStatus
  /** Оплата (FR-046): только OWNER и только у проведённой приёмки, иначе `null`. */
  paymentStatus: PaymentStatus | null
  lines: PurchaseLineView[]
  supplier: { id: number; name: string } | null
  /** Приёмка по заказу поставщику (FR-058, Sprint 9). */
  purchaseOrder: { id: number; number: number } | null
}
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

// ---------------------------------------------------------------- Sprint 4: списания, инвентаризация, сверка

export type WriteOffKind = 'REGULAR' | 'BULK_EXPIRED' | 'RETURN_DAMAGED' | 'REVERSAL'
export type WriteOffStatus = 'POSTED' | 'REVERSED'
export type WriteOffReason = 'EXPIRED' | 'DAMAGED' | 'SPOILED' | 'SHORTAGE' | 'RETURN_TO_SUPPLIER' | 'RETURN_DAMAGED' | 'OTHER'
/** Причины, которые выбирает пользователь (RETURN_DAMAGED создаёт только система, BR-100). */
export const WRITE_OFF_REASONS: readonly WriteOffReason[] = ['EXPIRED', 'DAMAGED', 'SPOILED', 'SHORTAGE', 'RETURN_TO_SUPPLIER', 'OTHER']

export interface WriteOffStaffLine {
  lineNo: number
  batchId: number
  batchNumber: number | null
  productId: number
  productName: string
  unit: Unit
  quantity: string
  reason: WriteOffReason
  comment: string | null
}
export interface WriteOffOwnerLine extends WriteOffStaffLine {
  unitCost: string
  costAmount: string
}
interface WriteOffBase {
  id: number
  number: number
  kind: WriteOffKind
  status: WriteOffStatus
  reversedWriteOffId: number | null
  businessDate: string
  postedAt: string
  reversedAt: string | null
}
export interface WriteOffStaffView extends WriteOffBase {
  lines: WriteOffStaffLine[]
}
export interface WriteOffOwnerView extends WriteOffBase {
  totalCost: string
  lines: WriteOffOwnerLine[]
}
export type WriteOffView = WriteOffStaffView | WriteOffOwnerView

/** Стоимость списания видит только OWNER (FR-127, AC-WO-08). */
export function isOwnerWriteOffView(view: WriteOffView): view is WriteOffOwnerView {
  return 'totalCost' in view
}

export interface WriteOffListItem {
  id: number
  number: number
  kind: WriteOffKind
  status: WriteOffStatus
  businessDate: string
  postedAt: string
  lineCount: number
  totalCost: string | null
}
export type WriteOffPage = { items: WriteOffListItem[]; page: number; size: number; totalItems: number; totalPages: number }
export interface WriteOffRequestLine {
  batchId: number
  quantity: string
  reason: WriteOffReason
  comment?: string
}

export interface ExpiredBatchItem {
  batchId: number
  batchNumber: number
  productId: number
  productName: string
  unit: Unit
  expiryDate: string
  quantity: string
  unitCost: string
  costAmount: string
}
export interface ExpiredPreview {
  batchCount: number
  totalCost: string
  batches: ExpiredBatchItem[]
}

export type StockCountScope = 'ALL' | 'CATEGORY' | 'LIST' | 'QUICK'
export type StockCountStatus = 'DRAFT' | 'POSTED'
export type AdjustmentReason = 'RECOUNT' | 'SHORTAGE' | 'SURPLUS' | 'INPUT_ERROR' | 'OTHER'
export const ADJUSTMENT_REASONS: readonly AdjustmentReason[] = ['RECOUNT', 'SHORTAGE', 'SURPLUS', 'INPUT_ERROR', 'OTHER']

export interface StockCountStaffLine {
  productId: number
  productName: string
  unit: Unit
  trackExpiry: boolean
  bookQty: string | null
  expectedQtyAtEntry: string | null
  countedQty: string | null
  countedAt: string | null
  reason: AdjustmentReason | null
  comment: string | null
  expiryDate: string | null
  qtyAtPosting: string | null
  diffQty: string | null
  changedDuringCount: boolean
}
export interface StockCountOwnerLine extends StockCountStaffLine {
  enteredUnitCost: string | null
  unitCost: string | null
  costAmount: string | null
}
interface StockCountBase {
  id: number
  number: number | null
  scopeType: StockCountScope
  categoryId: number | null
  status: StockCountStatus
  businessDate: string | null
  createdAt: string
  postedAt: string | null
  version: number
  lineCount: number
  countedCount: number
}
export interface StockCountStaffView extends StockCountBase {
  lines: StockCountStaffLine[]
}
export interface StockCountOwnerView extends StockCountBase {
  shortageCost: string | null
  surplusCost: string | null
  lines: StockCountOwnerLine[]
}
export type StockCountView = StockCountStaffView | StockCountOwnerView

/** Суммы недостач и излишков видит только OWNER (FR-087, AC-ADJ-05). */
export function isOwnerStockCountView(view: StockCountView): view is StockCountOwnerView {
  return 'shortageCost' in view
}

export interface StockCountListItem {
  id: number
  number: number | null
  scopeType: StockCountScope
  status: StockCountStatus
  businessDate: string | null
  createdAt: string
  postedAt: string | null
  lineCount: number
  countedCount: number
  shortageCost: string | null
  surplusCost: string | null
}
export type StockCountPage = { items: StockCountListItem[]; page: number; size: number; totalItems: number; totalPages: number }
export interface StockCountEntry {
  productId: number
  countedQty: string | null
  reason?: AdjustmentReason
  comment?: string
  expiryDate?: string
  unitCost?: string | null
}
export interface StaleLine {
  productId: number
  productName: string
  expectedAtEntry: string
  current: string
  counted: string
}

export interface StockValueView {
  totalValue: string
  productCount: number
  totalQty: string
  asOf: string
}
export interface ReconciliationIssue {
  kind: 'BATCH_VS_MOVEMENTS' | 'PRODUCT_VS_BATCHES'
  productId: number
  productName: string | null
  batchId: number | null
  batchNumber: number | null
  expected: string
  actual: string
  difference: string
}
export interface ReconciliationView {
  id: number
  trigger: 'SCHEDULED' | 'MANUAL'
  startedAt: string
  finishedAt: string
  issueCount: number
  issues: ReconciliationIssue[]
}
export interface ImportResultView {
  rows: number
  products: number
  openingBalances: number
  importNumber: number | null
  dryRun: boolean
}
export interface ImportRowError {
  row: number
  field: string
  code: string
}

// ---------------------------------------------------------------- Sprint 5: касса и продажи

export type PaymentMethod = 'CASH' | 'CARD' | 'TRANSFER'
export const PAYMENT_METHODS: readonly PaymentMethod[] = ['CASH', 'CARD', 'TRANSFER']
export type DiscountType = 'PERCENT' | 'AMOUNT'
export type SaleRequest = Schemas['SaleRequest']
export type SaleRequestLine = Schemas['SaleRequestLine']

export interface SaleQuotePart {
  batchId: number
  batchNumber: number | null
  expiryDate: string | null
  quantity: string
  unitPrice: string
  manual: boolean
}
export interface SaleQuoteLine {
  line: number
  productId: number
  productName: string
  unit: Unit
  quantity: string
  basePrice: string
  grossAmount: string
  markdownAmount: string
  lineDiscountAmount: string
  receiptDiscountAmount: string
  totalAmount: string
  parts: SaleQuotePart[]
}
/** EXPIRES_SOON — всем; BELOW_COST — только OWNER (BR-085). `line` — индекс строки запроса с 0. */
export interface SaleQuoteWarning {
  line: number
  code: 'EXPIRES_SOON' | 'BELOW_COST'
}
export interface SaleQuote {
  lines: SaleQuoteLine[]
  grossAmount: string
  discountAmount: string
  totalAmount: string
  warnings: SaleQuoteWarning[]
}

export interface SaleAllocationView {
  batchId: number
  batchNumber: number | null
  quantity: string
  unitPrice: string
  manual: boolean
}
export interface SaleStaffLine {
  lineNo: number
  productId: number
  productName: string
  unit: Unit
  quantity: string
  basePrice: string
  grossAmount: string
  markdownAmount: string
  lineDiscountType: DiscountType | null
  lineDiscountValue: string | null
  lineDiscountAmount: string
  receiptDiscountAmount: string
  totalAmount: string
  allocations: SaleAllocationView[]
}
export interface SaleOwnerLine extends SaleStaffLine {
  unitCost: string
  costAmount: string
  belowCost: boolean
}
export interface SaleStaffView {
  id: number
  number: number
  postedAt: string
  businessDate: string
  cashier: { id: number; fullName: string | null }
  paymentMethod: PaymentMethod
  grossAmount: string
  discountAmount: string
  totalAmount: string
  receiptDiscountPct: string | null
  cashReceived: string | null
  changeAmount: string | null
  lines: SaleStaffLine[]
}
export interface SaleOwnerView extends Omit<SaleStaffView, 'lines'> {
  lines: SaleOwnerLine[]
  costAmount: string
  grossProfit: string
}
export type SaleView = SaleStaffView | SaleOwnerView

/** Себестоимость и прибыль продажи видит только OWNER (правило 7). */
export function isOwnerSaleView(view: SaleView): view is SaleOwnerView {
  return 'costAmount' in view
}

export interface SaleListItem {
  id: number
  number: number
  postedAt: string
  businessDate: string
  cashier: { id: number; fullName: string | null }
  paymentMethod: PaymentMethod
  lineCount: number
  totalAmount: string
  discountAmount: string
  grossProfit?: string
}
export type SalePage = { items: SaleListItem[]; page: number; size: number; totalItems: number; totalPages: number }
export interface SaleSummary {
  count: number
  totalAmount: string
}

// Sprint 6: расходы, отчёты, панель владельца (API.md §5.11–5.12, D-060)
export type ExpensePaymentMethod = 'CASH' | 'CARD' | 'TRANSFER' | 'OTHER'
export const EXPENSE_PAYMENT_METHODS: readonly ExpensePaymentMethod[] = ['CASH', 'CARD', 'TRANSFER', 'OTHER']
export type ExpenseRequest = Schemas['ExpenseRequest']

export interface ExpenseCategoryView {
  id: number
  name: string
  system: boolean
  active: boolean
  version: number
}

export interface ExpenseView {
  id: number
  expenseDate: string
  categoryId: number
  categoryName: string
  amount: string
  paymentMethod: ExpensePaymentMethod
  comment: string | null
  /** Расход создан по шаблону (FR-166). */
  recurringExpenseId: number | null
  version: number
}

export interface ExpenseCategoryTotal {
  categoryId: number
  name: string
  amount: string
}

export interface ExpenseListResponse {
  from: string
  to: string
  items: ExpenseView[]
  page: number
  size: number
  totalItems: number
  totalPages: number
  total: string
  byCategory: ExpenseCategoryTotal[]
}

export type SalesGrouping = 'DAY' | 'PRODUCT' | 'CATEGORY' | 'CASHIER' | 'PAYMENT_METHOD'
export const SALES_GROUPINGS: readonly SalesGrouping[] = ['DAY', 'PRODUCT', 'CATEGORY', 'CASHIER', 'PAYMENT_METHOD']
export type LossGrouping = 'REASON' | 'PRODUCT' | 'CATEGORY'
export const LOSS_GROUPINGS: readonly LossGrouping[] = ['REASON', 'PRODUCT', 'CATEGORY']

/** Строка отчёта о продажах, прибыли, маржинальности и скидках; key = "0" у «без категории». */
export interface SalesReportRow {
  key: string
  label: string | null
  unit: Unit | null
  saleCount: number
  quantity: string | null
  grossSales: string
  markdown: string
  lineDiscounts: string
  receiptDiscounts: string
  discounts: string
  salesRevenue: string
  returns: string
  netRevenue: string
  averageCheck: string | null
  costOfSales: string
  grossProfit: string
  grossMarginPct: string | null
  returnCount: number
  /** Скидки возвращённых позиций (AC-DISC-08). */
  returnedDiscounts: string
  netDiscounts: string
}

export interface SalesReportResponse {
  from: string
  to: string
  groupBy: SalesGrouping
  rows: SalesReportRow[]
  totals: SalesReportRow
  disclaimer: string
}

export interface MarginReportResponse {
  from: string
  to: string
  products: SalesReportRow[]
  categories: SalesReportRow[]
  topByProfit: SalesReportRow[]
  topByRevenue: SalesReportRow[]
  totals: SalesReportRow
  disclaimer: string
}

export interface PnlResponse {
  from: string
  to: string
  grossSales: string
  discounts: string
  salesRevenue: string
  returns: string
  netRevenue: string
  costOfSales: string
  grossProfit: string
  grossMarginPct: string | null
  losses: { writeOffs: string; stockCountNet: string; total: string }
  expenses: { total: string; byCategory: ExpenseCategoryTotal[] }
  operatingProfit: string
  disclaimer: string
}

export interface WriteOffReportRow {
  key: string
  label: string | null
  unit: Unit | null
  documents: number
  quantity: string | null
  cost: string
}

export interface WriteOffReportResponse {
  from: string
  to: string
  groupBy: LossGrouping
  rows: WriteOffReportRow[]
  totalCost: string
  disclaimer: string
}

export interface DashboardFigures {
  from: string
  to: string
  saleCount: number
  salesRevenue: string
  averageCheck: string | null
  grossProfit: string
  returnCount: number
  returns: string
  netRevenue: string
}

export interface OwnerDashboardResponse {
  businessDate: string
  today: DashboardFigures
  sameDayLastWeek: DashboardFigures
  monthToDate: DashboardFigures
  monthDays: { date: string; saleCount: number; salesRevenue: string; grossProfit: string; returns: string; netRevenue: string }[]
  disclaimer: string
}

// ---------------------------------------------------------------- Sprint 7: возвраты (API.md §5.8)

export type ReturnCondition = 'SALEABLE' | 'DAMAGED'

export interface ReturnableLine {
  saleItemId: number
  lineNo: number
  productId: number
  productName: string
  unit: Unit
  soldQty: string
  returnedQty: string
  returnableQty: string
  /** Сколько примут годным; остальное в истёкших партиях станет браком (FR-117). */
  saleableLimit: string
  lineTotal: string
  returnedAmount: string
}

export interface ReturnableSale {
  saleId: number
  saleNumber: number
  saleDate: string
  postedAt: string
  paymentMethod: PaymentMethod
  saleTotal: string
  windowDays: number
  lastReturnDay: string
  windowExpired: boolean
  lines: ReturnableLine[]
  previousReturns: { id: number; number: number; businessDate: string; refundAmount: string }[]
}

export interface CreateReturnRequest {
  saleId: number
  reasonComment?: string
  lines: { saleItemId: number; quantity: string; condition: ReturnCondition }[]
}

export interface ReturnPart {
  batchId: number
  batchNumber: number | null
  quantity: string
  damaged: boolean
}

export interface ReturnStaffLine {
  lineNo: number
  saleItemId: number
  productId: number
  productName: string
  unit: Unit
  quantity: string
  condition: ReturnCondition
  forcedDamaged: boolean
  refundAmount: string
  parts: ReturnPart[]
}

export interface ReturnOwnerLine extends ReturnStaffLine {
  unitCost: string
  costAmount: string
}

export interface ReturnStaffView {
  id: number
  number: number
  saleId: number
  saleNumber: number
  saleDate: string
  postedAt: string
  businessDate: string
  postedBy: { id: number; fullName: string | null }
  refundMethod: PaymentMethod
  refundAmount: string
  reasonComment: string | null
  damagedWriteOff: { id: number; number: number } | null
  lines: ReturnStaffLine[]
}

export interface ReturnOwnerView extends Omit<ReturnStaffView, 'lines'> {
  lines: ReturnOwnerLine[]
  costAmount: string
}

export type ReturnView = ReturnStaffView | ReturnOwnerView

export function isOwnerReturnView(view: ReturnView): view is ReturnOwnerView {
  return 'costAmount' in view
}

export interface ReturnListItem {
  id: number
  number: number
  saleId: number
  saleNumber: number | null
  postedAt: string
  businessDate: string
  postedBy: { id: number; fullName: string | null }
  refundMethod: PaymentMethod
  lineCount: number
  hasDamaged: boolean
  refundAmount: string
  costAmount?: string
}

export type ReturnPage = { items: ReturnListItem[]; page: number; size: number; totalItems: number; totalPages: number }

// ---------------------------------------------------------------- Sprint 8: сроки годности и риск (API.md §5.9)

export type RiskLevel = 'EXPIRED' | 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW'
export type ExpiryGroup = 'EXPIRED' | 'TODAY' | 'CRITICAL' | 'HIGH' | 'MEDIUM'
export type ExpiryAction = 'WRITE_OFF' | 'MARKDOWN' | 'MOVE_FRONT' | 'RETURN_TO_SUPPLIER'
export type RiskExplanationCode = 'EXPIRED' | 'BLOCKED' | 'NO_SALES' | 'AT_RISK' | 'NO_RISK'

export interface RiskBatchStaff {
  batchId: number
  batchNumber: number
  product: { id: number; name: string; unit: Unit }
  expiryDate: string
  daysLeft: number
  sellDays: number
  qtyOnHand: string
  expectedSold: string
  riskQty: string
  level: RiskLevel
  group: ExpiryGroup | null
  blocked: boolean
  markedDown: boolean
  dailyDemand: string
  lowData: boolean
  recommendedActions: ExpiryAction[]
  explanation: { code: RiskExplanationCode; params: Record<string, string> }
}

export interface RiskBatchOwner extends RiskBatchStaff {
  avgCost: string
  price: string
  valueAtCost: string
  valueAtRetail: string
}

export type RiskBatch = RiskBatchStaff | RiskBatchOwner

export function isOwnerRiskBatch(batch: RiskBatch): batch is RiskBatchOwner {
  return 'valueAtCost' in batch
}

export interface ExpiryThresholds {
  t1Days: number
  t2Days: number
  t3Days: number
  windowDays: number
  blockOnExpiryDay: boolean
}

export interface ExpiryLists {
  today: string
  thresholds: ExpiryThresholds
  groups: { group: ExpiryGroup; batches: RiskBatch[] }[]
}

export interface RiskResponse {
  today: string
  thresholds: ExpiryThresholds
  batches: RiskBatch[]
}

export interface RiskSummary {
  today: string
  levels: { level: RiskLevel; batchCount: number; valueAtCost: string; valueAtRetail: string }[]
  atRiskValueAtCost: string
  expiredBatchCount: number
  todayBatchCount: number
}

export interface ExpiryActionDone {
  id: number
  batchId: number
  action: ExpiryAction
  levelAtAction: RiskLevel
  doneAt: string
  doneBy: { id: number; fullName: string | null }
  linkedDocType: 'WRITE_OFF' | null
  linkedDocId: number | null
  comment: string | null
}

export interface ExpiryActionItem {
  batch: RiskBatch
  availableActions: ExpiryAction[]
  done: ExpiryActionDone[]
}

export interface ExpiryActions {
  today: string
  items: ExpiryActionItem[]
}

export interface ExpiryActionRequest {
  batchId: number
  action: ExpiryAction
  linkedDocType?: 'WRITE_OFF'
  linkedDocId?: number
  comment?: string
}

export interface SavedRow {
  batchId: number
  batchNumber: number
  productId: number
  productName: string
  unit: Unit
  level: RiskLevel
  eventDate: string
  riskQtyAtEvent: string
  soldAfter: string
  counted: string
  saved: string
}

export interface SavedReport {
  from: string
  to: string
  total: string
  rows: SavedRow[]
}

export interface RecalculateResult {
  recalculatedAt: string
  newEvents: number
}

// ---------------------------------------------------------------- Sprint 9: пополнение и заказы поставщику (§5.5, §5.10)

export type PurchaseOrderStatus = 'DRAFT' | 'ORDERED' | 'PARTIALLY_RECEIVED' | 'RECEIVED' | 'CANCELLED'
export type ReplenishmentFlag = 'URGENT' | 'LOW_DATA' | 'CAPPED_BY_SHELF_LIFE' | 'MIN_ORDER_EXCEEDS_SHELF_LIFE'
export type SupplierSource = 'PREFERRED' | 'LAST_PURCHASE' | 'NONE'

/** Объяснение рекомендации числами (FR-192, BR-177): текст собирает шаблон `replenishment:explanation`. */
export interface ReplenishmentExplanationParams {
  D: string
  periodDays: number
  L: number
  R: number
  safetyDays: number
  SS: string
  ROP: string
  T: string
  stock: string
  expiringBeforeDelivery: string
  A: string
  E: string
  expected: {
    orderId: number
    orderNumber: number
    expectedDate: string
    quantity: string
    overdueDays: number
    counted: boolean
  }[]
  need: string
  multiple: string
  minOrder: string
  cap: string | null
  result: string
  recommended: boolean
  flags: ReplenishmentFlag[]
}

export interface ReplenishmentExplanation {
  code: 'REPLENISHMENT_EXPLANATION'
  params: ReplenishmentExplanationParams
}

export interface ReplenishmentItem {
  product: { id: number; code: number; name: string; unit: Unit }
  supplier: { id: number; name: string } | null
  supplierSource: SupplierSource
  recommended: boolean
  quantity: string
  urgent: boolean
  lowData: boolean
  flags: ReplenishmentFlag[]
  explanation: ReplenishmentExplanation
}

export interface ReplenishmentGroup {
  supplier: { id: number; name: string } | null
  items: ReplenishmentItem[]
}

export interface ReplenishmentRecommendations {
  today: string
  total: number
  urgent: number
  groups: ReplenishmentGroup[]
}

export interface ReplenishmentSummary {
  today: string
  recommendations: number
  urgent: number
  expectedToday: number
  overdueOrders: number
}

export interface ReplenishmentOrderRequest {
  supplierId: number
  expectedDate?: string
  lines: { productId: number; quantity: string }[]
}

export interface ProductSupplierLink {
  supplierId: number
  name: string
  active: boolean
  leadTimeDays: number | null
  supplierLeadTimeDays: number | null
  lastPurchasePrice: string | null
  lastPurchaseAt: string | null
}

export interface ProductReplenishmentView {
  productId: number
  unit: Unit
  trackExpiry: boolean
  shelfLifeDays: number | null
  preferredSupplierId: number | null
  safetyDays: number | null
  orderMultiple: string | null
  minOrderQty: string | null
  defaults: { leadTimeDays: number; orderCycleDays: number; safetyDays: number }
  suppliers: ProductSupplierLink[]
}

export interface ProductReplenishmentRequest {
  preferredSupplierId?: number
  safetyDays?: number
  orderMultiple?: string
  minOrderQty?: string
  suppliers: { supplierId: number; leadTimeDays?: number }[]
}

export interface PurchaseOrderLine {
  id: number
  lineNo: number
  productId: number
  productName: string | null
  unit: Unit | null
  orderedQty: string
  receivedQty: string
  cancelledQty: string
  expectedQty: string
  recommendedQty: string | null
  explanation: ReplenishmentExplanation | null
}

export interface PurchaseOrderView {
  id: number
  number: number
  status: PurchaseOrderStatus
  supplier: { id: number; name: string | null }
  expectedDate: string | null
  overdueDays: number
  comment: string | null
  lines: PurchaseOrderLine[]
  createdAt: string
  orderedAt: string | null
  closedAt: string | null
  version: number
}

export interface PurchaseOrderListItem {
  id: number
  number: number
  status: PurchaseOrderStatus
  supplier: { id: number; name: string | null }
  expectedDate: string | null
  overdueDays: number
  lineCount: number
  createdAt: string
}

export type PurchaseOrderPage = {
  items: PurchaseOrderListItem[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export interface PurchaseOrderRequest {
  supplierId: number
  expectedDate?: string
  comment?: string
  lines: { productId: number; quantity: string }[]
  version?: number
}

export interface ExpectedDelivery {
  orderId: number
  number: number
  status: PurchaseOrderStatus
  supplier: { id: number; name: string | null }
  expectedDate: string
  overdueDays: number
  ignored: boolean
  lines: { productId: number; productName: string | null; unit: Unit | null; expectedQty: string }[]
}

export interface ExpectedDeliveries {
  today: string
  items: ExpectedDelivery[]
}

export interface ReceiptTemplate {
  orderId: number
  number: number
  supplier: { id: number; name: string | null }
  lines: { productId: number; productName: string; unit: Unit; trackExpiry: boolean; quantity: string; unitCost: string | null }[]
}

// ---------------------------------------------------------------- Sprint 10: панели, журнал, оплата, шаблоны

export type PaymentStatus = 'UNPAID' | 'PAID'

export interface SupplierPurchaseRow {
  id: number
  number: number
  businessDate: string
  invoiceNumber: string | null
  invoiceDate: string | null
  totalAmount: string
  paymentStatus: PaymentStatus
  paidAt: string | null
}

export interface SupplierPurchaseHistory {
  supplierId: number
  supplierName: string
  from: string
  to: string
  purchases: SupplierPurchaseRow[]
  total: string
  /** Неоплачено за всё время, не только за период. */
  unpaidTotal: string
  unpaidCount: number
}

export interface RecurringExpenseView {
  id: number
  categoryId: number
  categoryName: string
  amount: string
  paymentMethod: ExpensePaymentMethod
  dayOfMonth: number
  comment: string | null
  active: boolean
  lastGeneratedFor: string | null
  version: number
}

export interface RecurringExpenseRequest {
  categoryId: number
  amount: string
  paymentMethod: ExpensePaymentMethod
  dayOfMonth: number
  comment?: string
  active?: boolean
  version?: number
}

export interface StaffDashboardResponse {
  businessDate: string
  expiry: { expired: number; today: number; critical: number; high: number; medium: number }
  lowStock: { productId: number; name: string; unit: Unit; stock: string; urgent: boolean }[]
  lowStockTotal: number
  ownSaleCount: number
  /** Единственное денежное поле: сумма собственных чеков за сегодня (AC-DASH-03). */
  ownRevenue: string
}

export interface AuditLogEntry {
  id: number
  createdAt: string
  userId: number | null
  userName: string | null
  eventType: string
  entityType: string | null
  entityId: number | null
  oldValue: Record<string, unknown> | null
  newValue: Record<string, unknown> | null
}

export interface AuditLogPage {
  items: AuditLogEntry[]
  nextCursor: string | null
}
