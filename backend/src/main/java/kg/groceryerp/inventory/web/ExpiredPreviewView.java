package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.inventory.application.WriteOffService;

/** Предпросмотр массового списания истёкших (BR-106): только OWNER, поэтому со стоимостью. */
public record ExpiredPreviewView(int batchCount, @Schema(type = "string", example = "1250.40") String totalCost,
                                 List<Item> batches) {

    @Schema(name = "ExpiredBatchItem")
    public record Item(long batchId, long batchNumber, long productId, String productName, String unit,
                       LocalDate expiryDate, @Schema(type = "string", example = "4.000") String quantity,
                       @Schema(type = "string", example = "38.5000") String unitCost,
                       @Schema(type = "string", example = "154.00") String costAmount) {
    }

    static ExpiredPreviewView of(WriteOffService.ExpiredPreview p) {
        List<Item> items = p.batches().stream().map(e -> new Item(e.batch().getId(), e.batch().getNumber(),
                e.product().id(), e.product().name(), e.product().unit(), e.batch().getExpiryDate(),
                e.batch().getQtyOnHand().setScale(3).toPlainString(), e.unitCost().setScale(4).toPlainString(),
                e.costAmount().setScale(2).toPlainString())).toList();
        return new ExpiredPreviewView(items.size(), p.totalCost().setScale(2).toPlainString(), items);
    }
}
