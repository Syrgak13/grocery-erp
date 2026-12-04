package kg.groceryerp.suppliers.domain;

import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/** Поля поставщика (FR-041, FR-043) с проверкой: пустые строки превращаются в null. */
public record SupplierDetails(String name, String contactPerson, String phone, String note, Integer leadTimeDays,
                              Integer orderCycleDays) {

    public SupplierDetails {
        name = name == null ? null : name.strip();
        contactPerson = blankToNull(contactPerson);
        phone = blankToNull(phone);
        note = blankToNull(note);
    }

    public void validate() {
        if (name == null || name.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "name");
        }
        if (name.length() > 120) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "name");
        }
        if (contactPerson != null && contactPerson.length() > 120) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "contactPerson");
        }
        if (phone != null && phone.length() > 40) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "phone");
        }
        if (note != null && note.length() > 1000) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "note");
        }
        // AC-SUP-02: срок поставки 0–60, цикл заказа 1–30 дней
        if (leadTimeDays != null && (leadTimeDays < 0 || leadTimeDays > 60)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "leadTimeDays");
        }
        if (orderCycleDays != null && (orderCycleDays < 1 || orderCycleDays > 30)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "orderCycleDays");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
