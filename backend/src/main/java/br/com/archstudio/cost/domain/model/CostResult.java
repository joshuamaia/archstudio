package br.com.archstudio.cost.domain.model;

import br.com.archstudio.shared.domain.model.ComponentCategory;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** @param unpriced components without any price, which make the total incomplete */
public record CostResult(String currency, BigDecimal monthly, BigDecimal annual, List<ComponentCost> components,
                         List<CategoryCost> categories, List<ProjectionPoint> projection, List<ScalingCost> scaling,
                         List<UUID> unpriced) {

    public record ComponentCost(UUID id, String name, ComponentCategory category, int instances, BigDecimal compute,
                                BigDecimal storage, BigDecimal transfer, BigDecimal messaging, BigDecimal managed,
                                BigDecimal fixed, BigDecimal variable, BigDecimal total, BigDecimal percentage) {
    }

    public record CategoryCost(String category, BigDecimal total, BigDecimal percentage) {
    }

    public record ProjectionPoint(int month, BigDecimal monthly, BigDecimal accumulated) {
    }

    /** Monthly total when every per-instance cost is multiplied. */
    public record ScalingCost(BigDecimal factor, BigDecimal monthly, BigDecimal increase) {
    }
}
