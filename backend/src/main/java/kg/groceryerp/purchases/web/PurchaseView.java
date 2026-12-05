package kg.groceryerp.purchases.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.purchases.domain.Purchase;
import kg.groceryerp.purchases.domain.PurchaseItem;

/**
 * Приёмка. Цены видят OWNER и автор документа с правом приёмки (FR-056): чужие документы STAFF
 * не получает вовсе, поэтому отдельная схема без цен не нужна.
 */
public record PurchaseView(long id, Long number, String status, SupplierRef supplier, String invoiceNumber,
                           LocalDate invoiceDate, LocalDate businessDate,
                           @Schema(type = "string", example = "924.00") String totalAmount,
                           List<Line> lines, Instant createdAt, Instant postedAt, Instant cancelledAt, long version,
                           OrderRef purchaseOrder,
                           @Schema(description = "UNPAID/PAID у проведённой приёмки, только OWNER (FR-046)", nullable = true)
                           String paymentStatus) {

    /** Заказ поставщику, по которому принят товар (FR-058), или {@code null}. */
    @Schema(name = "PurchaseOrderRef")
    public record OrderRef(long id, long number) {
    }

    @Schema(name = "PurchaseSupplierRef")
    public record SupplierRef(long id, String name) {
    }

    @Schema(name = "PurchaseLineView")
    public record Line(long id, int lineNo, long productId, String productName, String unit,
                       @Schema(type = "string", example = "24.000") String quantity,
                       @Schema(type = "string", example = "38.5000") String unitCost,
                       @Schema(type = "string", example = "924.00") String lineAmount,
                       LocalDate expiryDate, LocalDate productionDate, Long batchId, Long batchNumber) {
    }

    static PurchaseView of(Purchase p, String supplierName, Map<Long, Long> batchNumbers, Long orderNumber,
                           boolean owner) {
        List<Line> lines = p.getItems().stream().map(i -> line(i, batchNumbers)).toList();
        return new PurchaseView(p.getId(), p.getNumber(), p.getStatus().name(),
                p.getSupplierId() == null ? null : new SupplierRef(p.getSupplierId(), supplierName),
                p.getInvoiceNumber(), p.getInvoiceDate(), p.getBusinessDate(), p.total().setScale(2).toPlainString(),
                lines, p.getCreatedAt(), p.getPostedAt(), p.getCancelledAt(), p.getVersion(),
                p.getPurchaseOrderId() == null || orderNumber == null ? null
                        : new OrderRef(p.getPurchaseOrderId(), orderNumber),
                owner && p.getStatus() == kg.groceryerp.purchases.domain.PurchaseStatus.POSTED
                        ? p.getPaymentStatus().name() : null);
    }

    private static Line line(PurchaseItem i, Map<Long, Long> batchNumbers) {
        return new Line(i.getId(), i.getLineNo(), i.getProductId(), i.getProductName(), i.getUnit(),
                i.getQuantity().setScale(3).toPlainString(), i.getUnitCost().setScale(4).toPlainString(),
                i.getLineAmount().setScale(2).toPlainString(), i.getExpiryDate(), i.getProductionDate(), i.getBatchId(),
                i.getBatchId() == null ? null : batchNumbers.get(i.getBatchId()));
    }
}
