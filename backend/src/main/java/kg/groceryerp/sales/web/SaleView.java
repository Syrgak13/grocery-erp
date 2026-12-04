package kg.groceryerp.sales.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.sales.domain.Sale;
import kg.groceryerp.sales.domain.SaleAllocation;
import kg.groceryerp.sales.domain.SaleItem;

/**
 * Продажа (API.md §5.7). Себестоимость, прибыль и BELOW_COST — только в схеме OWNER (BR-085, правило 7).
 */
@Schema(oneOf = {SaleView.Owner.class, SaleView.Staff.class})
public sealed interface SaleView {

    @Schema(name = "SaleCashier")
    record Cashier(long id, String fullName) {
    }

    @Schema(name = "SaleAllocationView")
    record Allocation(long batchId, Long batchNumber,
                      @Schema(type = "string", example = "2.000") String quantity,
                      @Schema(type = "string", example = "55.00") String unitPrice,
                      boolean manual) {
    }

    @Schema(name = "SaleStaffLine")
    record StaffLine(int lineNo, long productId, String productName, String unit,
                     @Schema(type = "string", example = "2.000") String quantity,
                     @Schema(type = "string", example = "55.00") String basePrice,
                     @Schema(type = "string", example = "110.00") String grossAmount,
                     @Schema(type = "string", example = "0.00") String markdownAmount,
                     @Schema(nullable = true) String lineDiscountType,
                     @Schema(type = "string", nullable = true, example = "10.00") String lineDiscountValue,
                     @Schema(type = "string", example = "11.00") String lineDiscountAmount,
                     @Schema(type = "string", example = "0.00") String receiptDiscountAmount,
                     @Schema(type = "string", example = "99.00") String totalAmount,
                     List<Allocation> allocations) {
    }

    @Schema(name = "SaleOwnerLine")
    record OwnerLine(int lineNo, long productId, String productName, String unit,
                     @Schema(type = "string", example = "2.000") String quantity,
                     @Schema(type = "string", example = "55.00") String basePrice,
                     @Schema(type = "string", example = "110.00") String grossAmount,
                     @Schema(type = "string", example = "0.00") String markdownAmount,
                     @Schema(nullable = true) String lineDiscountType,
                     @Schema(type = "string", nullable = true, example = "10.00") String lineDiscountValue,
                     @Schema(type = "string", example = "11.00") String lineDiscountAmount,
                     @Schema(type = "string", example = "0.00") String receiptDiscountAmount,
                     @Schema(type = "string", example = "99.00") String totalAmount,
                     List<Allocation> allocations,
                     @Schema(type = "string", example = "38.5000") String unitCost,
                     @Schema(type = "string", example = "77.00") String costAmount,
                     @Schema(description = "Итог строки ниже себестоимости (BR-085)") boolean belowCost) {
    }

    @Schema(name = "SaleStaffView")
    record Staff(long id, long number, Instant postedAt, LocalDate businessDate, Cashier cashier, String paymentMethod,
                 @Schema(type = "string", example = "110.00") String grossAmount,
                 @Schema(type = "string", example = "11.00") String discountAmount,
                 @Schema(type = "string", example = "99.00") String totalAmount,
                 @Schema(type = "string", nullable = true, example = "5.00") String receiptDiscountPct,
                 @Schema(type = "string", nullable = true, example = "100.00") String cashReceived,
                 @Schema(type = "string", nullable = true, example = "1.00") String changeAmount,
                 List<StaffLine> lines) implements SaleView {
    }

    @Schema(name = "SaleOwnerView")
    record Owner(long id, long number, Instant postedAt, LocalDate businessDate, Cashier cashier, String paymentMethod,
                 @Schema(type = "string", example = "110.00") String grossAmount,
                 @Schema(type = "string", example = "11.00") String discountAmount,
                 @Schema(type = "string", example = "99.00") String totalAmount,
                 @Schema(type = "string", nullable = true, example = "5.00") String receiptDiscountPct,
                 @Schema(type = "string", nullable = true, example = "100.00") String cashReceived,
                 @Schema(type = "string", nullable = true, example = "1.00") String changeAmount,
                 List<OwnerLine> lines,
                 @Schema(type = "string", example = "77.00") String costAmount,
                 @Schema(type = "string", example = "22.00") String grossProfit) implements SaleView {
    }

    static SaleView of(Sale sale, boolean owner, String cashierName, Map<Long, Long> batchNumbers) {
        Cashier cashier = new Cashier(sale.getCashierId(), cashierName);
        String pct = text(sale.getReceiptDiscountPct());
        if (!owner) {
            return new Staff(sale.getId(), sale.getNumber(), sale.getPostedAt(), sale.getBusinessDate(), cashier,
                    sale.getPaymentMethod().name(), text(sale.getGrossAmount()), text(sale.getDiscountAmount()),
                    text(sale.getTotalAmount()), pct, text(sale.getCashReceived()), text(sale.getChangeAmount()),
                    sale.getItems().stream().map(i -> staffLine(i, batchNumbers)).toList());
        }
        return new Owner(sale.getId(), sale.getNumber(), sale.getPostedAt(), sale.getBusinessDate(), cashier,
                sale.getPaymentMethod().name(), text(sale.getGrossAmount()), text(sale.getDiscountAmount()),
                text(sale.getTotalAmount()), pct, text(sale.getCashReceived()), text(sale.getChangeAmount()),
                sale.getItems().stream().map(i -> ownerLine(i, batchNumbers)).toList(),
                text(sale.getCostAmount()), text(sale.getTotalAmount().subtract(sale.getCostAmount())));
    }

    private static StaffLine staffLine(SaleItem i, Map<Long, Long> numbers) {
        return new StaffLine(i.getLineNo(), i.getProductId(), i.getProductName(), i.getUnit(),
                i.getQuantity().setScale(3).toPlainString(), text(i.getBasePrice()), text(i.getGrossAmount()),
                text(i.getMarkdownAmount()), i.getLineDiscountType() == null ? null : i.getLineDiscountType().name(),
                text(i.getLineDiscountValue()), text(i.getLineDiscountAmount()), text(i.getReceiptDiscountAmount()),
                text(i.getTotalAmount()), allocations(i, numbers));
    }

    private static OwnerLine ownerLine(SaleItem i, Map<Long, Long> numbers) {
        return new OwnerLine(i.getLineNo(), i.getProductId(), i.getProductName(), i.getUnit(),
                i.getQuantity().setScale(3).toPlainString(), text(i.getBasePrice()), text(i.getGrossAmount()),
                text(i.getMarkdownAmount()), i.getLineDiscountType() == null ? null : i.getLineDiscountType().name(),
                text(i.getLineDiscountValue()), text(i.getLineDiscountAmount()), text(i.getReceiptDiscountAmount()),
                text(i.getTotalAmount()), allocations(i, numbers), i.getUnitCost().setScale(4).toPlainString(),
                text(i.getCostAmount()), i.getTotalAmount().compareTo(i.getCostAmount()) < 0);
    }

    private static List<Allocation> allocations(SaleItem item, Map<Long, Long> numbers) {
        return item.getAllocations().stream().map((SaleAllocation a) -> new Allocation(a.getBatchId(),
                numbers.get(a.getBatchId()), a.getQuantity().setScale(3).toPlainString(), text(a.getUnitPrice()),
                a.isManual())).toList();
    }

    static String text(BigDecimal value) {
        return value == null ? null : value.setScale(2).toPlainString();
    }
}
