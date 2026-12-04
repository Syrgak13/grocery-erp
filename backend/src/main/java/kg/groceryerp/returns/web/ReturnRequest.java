package kg.groceryerp.returns.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import kg.groceryerp.returns.application.ReturnService;
import kg.groceryerp.returns.domain.ReturnCondition;

/** CreateReturnRequest (API.md §5.8). Количество — строкой (CLAUDE.md, правило 1). */
@Schema(name = "CreateReturnRequest")
record ReturnRequest(Long saleId, @Schema(nullable = true, maxLength = 500) String reasonComment, List<Line> lines) {

    @Schema(name = "CreateReturnLine")
    record Line(Long saleItemId, @Schema(type = "string", example = "1") String quantity, ReturnCondition condition) {
    }

    ReturnService.Input input() {
        return new ReturnService.Input(saleId, reasonComment, lines == null ? null : lines.stream()
                .map(l -> l == null ? null : new ReturnService.LineInput(l.saleItemId(), l.quantity(), l.condition()))
                .toList());
    }
}
