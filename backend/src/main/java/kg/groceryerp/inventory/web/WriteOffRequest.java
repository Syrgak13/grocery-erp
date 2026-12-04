package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import kg.groceryerp.inventory.application.WriteOffService;
import kg.groceryerp.inventory.domain.WriteOffReason;

/** Списание: строки «партия, количество, причина, комментарий» (FR-121, API.md §5.6). */
public record WriteOffRequest(List<Line> lines) {

    @Schema(name = "WriteOffRequestLine")
    public record Line(Long batchId, @Schema(type = "string", example = "2.000") String quantity, WriteOffReason reason,
                       String comment) {
    }

    List<WriteOffService.LineInput> input() {
        return lines == null ? null : lines.stream()
                .map(l -> l == null ? null : new WriteOffService.LineInput(l.batchId(), l.quantity(), l.reason(), l.comment()))
                .toList();
    }
}
