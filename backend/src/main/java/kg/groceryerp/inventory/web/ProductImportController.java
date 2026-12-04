package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import kg.groceryerp.inventory.application.ProductImportJob;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Импорт товаров и начальных остатков (API.md §5.3, FR-027). Маршрут в каталоге, но реализован складом:
 * начальные остатки — это движения, а склад зависит от каталога, не наоборот.
 */
@RestController
@RequestMapping("/api/v1/products/import")
@Tag(name = "Каталог")
class ProductImportController {

    static final long MAX_FILE_BYTES = 2L * 1024 * 1024;

    private final ProductImportJob imports;

    ProductImportController(ProductImportJob imports) {
        this.imports = imports;
    }

    // Без consumes: проверка прав (403) должна срабатывать раньше, чем проверка типа содержимого (415)
    @PostMapping
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Импорт CSV: всё или ничего, ошибки — 422 IMPORT_INVALID со строками; dryRun=true — только проверка")
    ImportResultView importProducts(CurrentUser user, @RequestParam(name = "file", required = false) MultipartFile file,
                                    @RequestParam(defaultValue = "false") boolean dryRun) {
        if (file == null || file.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "file");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "file", java.util.Map.of("max", MAX_FILE_BYTES));
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "file");
        }
        var result = imports.run(user, bytes, dryRun);
        return new ImportResultView(result.rows(), result.products(), result.openingBalances(), result.importNumber(),
                result.dryRun());
    }

    @GetMapping(value = "/template", produces = "text/csv")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Шаблон CSV для импорта")
    ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"products-template.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(ProductImportJob.template().getBytes(StandardCharsets.UTF_8));
    }
}
