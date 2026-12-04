package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;

/** Цена уценки партии (FR-064), строка с 2 знаками. */
public record MarkdownRequest(@Schema(type = "string", example = "30.00") String price) {
}
