package com.warehouse.service.order;

import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class PriceCalculatorService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal CASHLESS_DIVISOR = new BigDecimal("0.9");

    public BigDecimal calculateFinalUnitPrice(BigDecimal basePrice, BigDecimal discountPercent, String paymentType) {
        if (basePrice == null || basePrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Базовая цена должна быть больше нуля");
        }

        BigDecimal safeDiscount = (discountPercent != null) ? discountPercent : BigDecimal.ZERO;
        BigDecimal discountMultiplier = HUNDRED.subtract(safeDiscount)
                .divide(HUNDRED, 6, RoundingMode.HALF_UP);

        BigDecimal priceAfterDiscount = basePrice.multiply(discountMultiplier);

        if ("CASHLESS".equalsIgnoreCase(paymentType)) {
            return priceAfterDiscount.divide(CASHLESS_DIVISOR, 2, RoundingMode.HALF_UP);
        }

        return priceAfterDiscount.setScale(2, RoundingMode.HALF_UP);
    }
}
