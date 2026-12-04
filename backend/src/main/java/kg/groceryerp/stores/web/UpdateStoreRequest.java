package kg.groceryerp.stores.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.stores.application.StoreUpdate;
import kg.groceryerp.stores.domain.StoreSettingsValues;

/**
 * {@code PUT /store} (FR-011). Диапазоны — DATABASE §3.1. Поля {@code currency} и {@code timeZone}
 * приняты только затем, чтобы ответить понятной ошибкой {@code FIELD_NOT_EDITABLE} (FR-012, AC-STORE-03),
 * а не общей «неизвестное поле».
 */
public record UpdateStoreRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 300) String address,
        @Size(max = 30) @Pattern(regexp = "^[0-9 +()-]*$") String phone,
        @NotNull Boolean blockOnExpiryDay,
        @NotNull @Min(1) @Max(60) Integer expiryT1Days,
        @NotNull @Min(1) @Max(60) Integer expiryT2Days,
        @NotNull @Min(1) @Max(60) Integer expiryT3Days,
        @NotNull @Min(7) @Max(90) Integer riskWindowDays,
        @NotNull @DecimalMin("0.00") @DecimalMax("50.00") @Digits(integer = 2, fraction = 2)
        @Schema(type = "string", example = "10.00") BigDecimal staffDiscountLimitPct,
        @NotNull @Min(0) @Max(30) Integer returnWindowDays,
        @NotNull @Min(0) @Max(60) Integer defaultLeadTimeDays,
        @NotNull @Min(1) @Max(30) Integer defaultOrderCycleDays,
        @NotNull @Min(0) @Max(30) Integer defaultSafetyDays,
        @NotNull @Min(1) @Max(60) Integer overdueOrderIgnoreDays,
        @NotNull @Min(0) Long version,
        @Schema(hidden = true) String currency,
        @Schema(hidden = true) String timeZone) {

    StoreUpdate toUpdate() {
        if (currency != null) {
            throw BusinessException.forField(ErrorCode.FIELD_NOT_EDITABLE, "currency");
        }
        if (timeZone != null) {
            throw BusinessException.forField(ErrorCode.FIELD_NOT_EDITABLE, "timeZone");
        }
        var values = new StoreSettingsValues(blockOnExpiryDay, expiryT1Days, expiryT2Days, expiryT3Days,
                riskWindowDays, staffDiscountLimitPct, returnWindowDays, defaultLeadTimeDays, defaultOrderCycleDays,
                defaultSafetyDays, overdueOrderIgnoreDays);
        return new StoreUpdate(name, address, phone, values, version);
    }
}
