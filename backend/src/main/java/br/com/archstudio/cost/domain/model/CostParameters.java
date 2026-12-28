package br.com.archstudio.cost.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

/** Prices informed by the user. Component properties are used for anything not present in {@code items}. */
public record CostParameters(String currency, BigDecimal sharedFixedCost, BigDecimal monthlyGrowthPercent,
                             int horizonMonths, Map<UUID, CostItem> items) {

    public record CostItem(Integer instances, BigDecimal costPerHour, BigDecimal hoursPerMonth, BigDecimal storageGb,
                           BigDecimal costPerGbMonth, BigDecimal transferGb, BigDecimal costPerGbTransfer,
                           BigDecimal messagesMillions, BigDecimal costPerMillionMessages,
                           BigDecimal managedServiceCost, BigDecimal fixedCost, BigDecimal variableCost) {
    }

    public CostParameters {
        if (currency == null || !currency.matches("[A-Z]{3}")) {
            throw DomainException.invalid("invalid-currency", "Currency must be a three-letter ISO 4217 code");
        }
        sharedFixedCost = nonNegative(sharedFixedCost);
        monthlyGrowthPercent = nonNegative(monthlyGrowthPercent);
        if (monthlyGrowthPercent.compareTo(BigDecimal.valueOf(1000)) > 0 || horizonMonths < 1 || horizonMonths > 60) {
            throw DomainException.invalid("invalid-projection", "Growth or horizon is out of range");
        }
        items = items == null ? Map.of() : items;
    }

    static BigDecimal nonNegative(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value.signum() < 0 || value.precision() - value.scale() > 15) {
            throw DomainException.invalid("invalid-amount", "Amounts must be positive and realistic");
        }
        return value;
    }
}
