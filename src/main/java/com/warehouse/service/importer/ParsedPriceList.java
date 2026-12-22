package com.warehouse.service.importer;

import java.math.BigDecimal;
import java.util.List;

public record ParsedPriceList(
        String lineCode,
        String priceType,
        List<ParsedCategory> categories
) {
    public record ParsedCategory(
            String name,
            int sortOrder,
            List<ParsedProduct> products
    ) {}

    public record ParsedProduct(
            String rawName,
            String normalizedName,
            BigDecimal price,
            int stockQty
    ) {}
}
