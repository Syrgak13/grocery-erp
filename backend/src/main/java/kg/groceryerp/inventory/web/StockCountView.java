package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.domain.StockCount;
import kg.groceryerp.inventory.domain.StockCountItem;

/** Инвентаризация: суммы недостач и излишков и себестоимость — только OWNER (FR-087, AC-ADJ-05). */
@Schema(oneOf = {StockCountView.Owner.class, StockCountView.Staff.class})
public sealed interface StockCountView {

    @Schema(name = "StockCountStaffView")
    record Staff(long id, Long number, String scopeType, Long categoryId, String status, LocalDate businessDate,
                 Instant createdAt, Instant postedAt, long version, int lineCount, int countedCount,
                 List<StaffLine> lines) implements StockCountView {
    }

    @Schema(name = "StockCountOwnerView")
    record Owner(long id, Long number, String scopeType, Long categoryId, String status, LocalDate businessDate,
                 Instant createdAt, Instant postedAt, long version, int lineCount, int countedCount,
                 @Schema(type = "string", nullable = true, example = "80.00") String shortageCost,
                 @Schema(type = "string", nullable = true, example = "0.00") String surplusCost,
                 List<OwnerLine> lines) implements StockCountView {
    }

    @Schema(name = "StockCountStaffLine")
    record StaffLine(long productId, String productName, String unit, boolean trackExpiry,
                     @Schema(type = "string", nullable = true, description = "Учёт сейчас (только черновик)") String bookQty,
                     @Schema(type = "string", nullable = true) String expectedQtyAtEntry,
                     @Schema(type = "string", nullable = true) String countedQty, Instant countedAt, String reason,
                     String comment, LocalDate expiryDate,
                     @Schema(type = "string", nullable = true) String qtyAtPosting,
                     @Schema(type = "string", nullable = true) String diffQty, boolean changedDuringCount) {
    }

    @Schema(name = "StockCountOwnerLine")
    record OwnerLine(long productId, String productName, String unit, boolean trackExpiry,
                     @Schema(type = "string", nullable = true) String bookQty,
                     @Schema(type = "string", nullable = true) String expectedQtyAtEntry,
                     @Schema(type = "string", nullable = true) String countedQty, Instant countedAt, String reason,
                     String comment, LocalDate expiryDate,
                     @Schema(type = "string", nullable = true) String qtyAtPosting,
                     @Schema(type = "string", nullable = true) String diffQty, boolean changedDuringCount,
                     @Schema(type = "string", nullable = true) String enteredUnitCost,
                     @Schema(type = "string", nullable = true) String unitCost,
                     @Schema(type = "string", nullable = true) String costAmount) {
    }

    static StockCountView of(StockCount c, boolean owner, Map<Long, BigDecimal> book) {
        int counted = (int) c.getItems().stream().filter(StockCountItem::isCounted).count();
        if (owner) {
            List<OwnerLine> lines = c.getItems().stream().map(i -> new OwnerLine(i.getProductId(), i.getProductName(),
                    i.getUnit(), i.isTrackExpiry(), bookQty(i, book), q(i.getExpectedQtyAtEntry()), q(i.getCountedQty()),
                    i.getCountedAt(), name(i.getReason()), i.getComment(), i.getNewBatchExpiryDate(), q(i.getQtyAtPosting()),
                    q(i.getDiffQty()), i.isChangedDuringCount(), c4(i.getOwnerUnitCost()), c4(i.getUnitCost()),
                    m(i.getCostAmount()))).toList();
            return new Owner(c.getId(), c.getNumber(), c.getScopeType().name(), c.getScopeCategoryId(),
                    c.getStatus().name(), c.getBusinessDate(), c.getCreatedAt(), c.getPostedAt(), c.getVersion(),
                    lines.size(), counted, m(c.getShortageCost()), m(c.getSurplusCost()), lines);
        }
        List<StaffLine> lines = c.getItems().stream().map(i -> new StaffLine(i.getProductId(), i.getProductName(),
                i.getUnit(), i.isTrackExpiry(), bookQty(i, book), q(i.getExpectedQtyAtEntry()), q(i.getCountedQty()),
                i.getCountedAt(), name(i.getReason()), i.getComment(), i.getNewBatchExpiryDate(), q(i.getQtyAtPosting()),
                q(i.getDiffQty()), i.isChangedDuringCount())).toList();
        return new Staff(c.getId(), c.getNumber(), c.getScopeType().name(), c.getScopeCategoryId(), c.getStatus().name(),
                c.getBusinessDate(), c.getCreatedAt(), c.getPostedAt(), c.getVersion(), lines.size(), counted, lines);
    }

    private static String bookQty(StockCountItem i, Map<Long, BigDecimal> book) {
        // Учёт «сейчас» имеет смысл только для черновика; у проведённого — qtyAtPosting
        return book == null ? null : q(book.getOrDefault(i.getProductId(), BigDecimal.ZERO));
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static String q(BigDecimal v) {
        return v == null ? null : v.setScale(3).toPlainString();
    }

    private static String c4(BigDecimal v) {
        return v == null ? null : v.setScale(4).toPlainString();
    }

    private static String m(BigDecimal v) {
        return v == null ? null : v.setScale(2).toPlainString();
    }
}
