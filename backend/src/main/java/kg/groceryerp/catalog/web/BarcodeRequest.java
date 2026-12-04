package kg.groceryerp.catalog.web;

import jakarta.validation.constraints.NotBlank;

public record BarcodeRequest(@NotBlank String barcode) {
}
