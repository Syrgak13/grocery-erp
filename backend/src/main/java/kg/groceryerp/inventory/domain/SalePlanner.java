package kg.groceryerp.inventory.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.StockSelling.Demand;
import kg.groceryerp.inventory.api.StockSelling.Part;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Распределение строк чека по партиям (BR-030–BR-033). Чистая функция над партиями с остатком: одна и та же
 * для предварительного расчёта и для проведения под блокировкой. Строки одного товара расходуют общий остаток.
 */
public final class SalePlanner {

    /** Распределение одной строки (без себестоимости — её добавляет вызывающий). */
    public record Planned(Demand demand, List<Part> parts) {
    }

    private SalePlanner() {
    }

    /** Партию можно продавать: активна, есть остаток, срок не истёк (BR-020, BR-021, BR-032). */
    public static boolean sellable(Batch batch, LocalDate today, boolean blockOnExpiryDay) {
        if (batch.isBlocked() || batch.getQtyOnHand().signum() <= 0) {
            return false;
        }
        LocalDate expiry = batch.getExpiryDate();
        return expiry == null || (blockOnExpiryDay ? expiry.isAfter(today) : !expiry.isBefore(today));
    }

    /**
     * @param batches все партии товаров чека с остатком (в том числе истёкшие и заблокированные)
     * @param productNames названия для сообщения EXPIRED_ONLY
     */
    public static List<Planned> plan(List<Demand> demands, List<Batch> batches, LocalDate today, boolean blockOnExpiryDay,
                                     Map<Long, String> productNames) {
        Map<Long, Batch> byId = new HashMap<>();
        Map<Long, BigDecimal> left = new HashMap<>();
        for (Batch batch : batches) {
            byId.put(batch.getId(), batch);
            left.put(batch.getId(), batch.getQtyOnHand());
        }
        List<Planned> result = new ArrayList<>();
        for (int i = 0; i < demands.size(); i++) {
            Demand demand = demands.get(i);
            String field = "lines[" + i + "].";
            List<Part> parts = new ArrayList<>();
            BigDecimal rest = demand.quantity();
            if (demand.manualBatchId() != null) {
                Batch manual = byId.get(demand.manualBatchId());
                if (manual == null || manual.getProductId() != demand.productId()) {
                    throw BusinessException.forField(ErrorCode.BATCH_DEPLETED, field + "manualBatchId");
                }
                if (manual.isBlocked()) {
                    throw BusinessException.forField(ErrorCode.BATCH_BLOCKED, field + "manualBatchId");
                }
                if (!sellable(manual, today, blockOnExpiryDay)) {
                    throw BusinessException.forField(ErrorCode.EXPIRED_BATCH, field + "manualBatchId");
                }
                BigDecimal take = left.get(manual.getId()).min(rest);
                if (take.signum() > 0) {
                    parts.add(part(manual, take, true));
                    left.put(manual.getId(), left.get(manual.getId()).subtract(take));
                    rest = rest.subtract(take);
                }
            }
            if (rest.signum() > 0) {
                List<FefoAllocator.Candidate> candidates = batches.stream()
                        .filter(b -> b.getProductId() == demand.productId() && sellable(b, today, blockOnExpiryDay))
                        .map(b -> new FefoAllocator.Candidate(b.getId(), b.getExpiryDate(), b.getReceivedAt(),
                                left.get(b.getId()), false))
                        .toList();
                var allocation = FefoAllocator.allocate(candidates, rest);
                if (allocation.isEmpty()) {
                    throw shortage(demand, batches, today, blockOnExpiryDay, field, productNames);
                }
                for (FefoAllocator.Allocation a : allocation.get()) {
                    Batch batch = byId.get(a.batchId());
                    parts.add(part(batch, a.quantity(), false));
                    left.put(batch.getId(), left.get(batch.getId()).subtract(a.quantity()));
                }
            }
            result.add(new Planned(demand, parts));
        }
        return result;
    }

    /** Нет годного остатка: только истёкшие — EXPIRED_ONLY (FR-147), иначе STOCK_INSUFFICIENT с доступным (AC-POS-02). */
    private static BusinessException shortage(Demand demand, List<Batch> batches, LocalDate today, boolean blockOnExpiryDay,
                                              String field, Map<Long, String> productNames) {
        BigDecimal available = BigDecimal.ZERO;
        boolean expired = false;
        for (Batch b : batches) {
            if (b.getProductId() != demand.productId()) {
                continue;
            }
            if (sellable(b, today, blockOnExpiryDay)) {
                available = available.add(b.getQtyOnHand());
            } else if (!b.isBlocked()) {
                expired = true;
            }
        }
        String name = productNames.getOrDefault(demand.productId(), "");
        if (available.signum() == 0 && expired) {
            return BusinessException.forField(ErrorCode.EXPIRED_ONLY, field + "productId",
                    Map.of("productId", demand.productId(), "productName", name));
        }
        return BusinessException.forField(ErrorCode.STOCK_INSUFFICIENT, field + "quantity",
                Map.of("productId", demand.productId(), "productName", name, "available", available.toPlainString()));
    }

    private static Part part(Batch batch, BigDecimal quantity, boolean manual) {
        return new Part(batch.getId(), batch.getNumber(), batch.getExpiryDate(), quantity, batch.getMarkdownPrice(), manual);
    }
}
