package br.com.archstudio.cost.domain.service;

import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.cost.domain.model.CostParameters.CostItem;
import br.com.archstudio.cost.domain.model.CostResult;
import br.com.archstudio.cost.domain.model.CostResult.CategoryCost;
import br.com.archstudio.cost.domain.model.CostResult.ComponentCost;
import br.com.archstudio.cost.domain.model.CostResult.ProjectionPoint;
import br.com.archstudio.cost.domain.model.CostResult.ScalingCost;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Properties;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

/** Monthly and projected cost. Intermediate values keep full precision; only presented amounts are rounded. */
public final class CostCalculator {

    /** 365 x 24 / 12, the usual convention for a full-time month. */
    private static final BigDecimal DEFAULT_HOURS = new BigDecimal("730");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final MathContext PRECISION = MathContext.DECIMAL64;

    private CostCalculator() {
    }

    public static CostResult calculate(ArchitectureModel model, CostParameters p) {
        List<ComponentCost> raw = model.components().stream().map(c -> cost(c, p.items().get(c.id()))).toList();
        BigDecimal components = sum(raw, ComponentCost::total);
        BigDecimal monthly = components.add(p.sharedFixedCost());

        List<ComponentCost> priced = raw.stream().filter(c -> c.total().signum() > 0)
                .map(c -> new ComponentCost(c.id(), c.name(), c.category(), c.instances(), money(c.compute()),
                        money(c.storage()), money(c.transfer()), money(c.messaging()), money(c.managed()), money(c.fixed()),
                        money(c.variable()), money(c.total()), percentage(c.total(), monthly)))
                .sorted(Comparator.comparing(ComponentCost::total).reversed().thenComparing(ComponentCost::name)).toList();
        List<UUID> unpriced = raw.stream().filter(c -> c.total().signum() == 0).map(ComponentCost::id).toList();

        Map<String, BigDecimal> byCategory = new TreeMap<>();
        raw.forEach(c -> byCategory.merge(c.category().name(), c.total(), BigDecimal::add));
        if (p.sharedFixedCost().signum() > 0) {
            byCategory.put("SHARED", p.sharedFixedCost());
        }
        List<CategoryCost> categories = byCategory.entrySet().stream().filter(e -> e.getValue().signum() > 0)
                .map(e -> new CategoryCost(e.getKey(), money(e.getValue()), percentage(e.getValue(), monthly)))
                .sorted(Comparator.comparing(CategoryCost::total).reversed()).toList();

        BigDecimal usage = sum(raw, c -> c.storage().add(c.transfer()).add(c.messaging()).add(c.variable()));
        BigDecimal instances = sum(raw, ComponentCost::compute);
        return new CostResult(p.currency(), money(monthly), money(monthly.multiply(BigDecimal.valueOf(12))), priced,
                categories, projection(monthly.subtract(usage), usage, p), scaling(monthly, instances), unpriced);
    }

    private static ComponentCost cost(ComponentNode c, CostItem item) {
        Function<Function<CostItem, BigDecimal>, Function<String, BigDecimal>> read = getter -> key -> {
            BigDecimal explicit = item == null ? null : getter.apply(item);
            BigDecimal value = explicit != null ? explicit : Properties.decimal(c.properties(), key).orElse(null);
            return validated(value);
        };
        int instances = item != null && item.instances() != null ? item.instances() : c.replicas();
        if (instances < 0 || instances > 100_000) {
            throw DomainException.invalid("invalid-amount", "Instances out of range for " + c.name());
        }
        BigDecimal hours = read.apply(CostItem::hoursPerMonth).apply("hoursPerMonth");
        boolean hoursInformed = item != null && item.hoursPerMonth() != null || c.properties().containsKey("hoursPerMonth");
        BigDecimal compute = read.apply(CostItem::costPerHour).apply("costPerHour")
                .multiply(hoursInformed ? hours : DEFAULT_HOURS).multiply(BigDecimal.valueOf(instances));
        BigDecimal storage = read.apply(CostItem::storageGb).apply("storageGb")
                .multiply(read.apply(CostItem::costPerGbMonth).apply("costPerGbMonth"));
        BigDecimal transfer = read.apply(CostItem::transferGb).apply("transferGb")
                .multiply(read.apply(CostItem::costPerGbTransfer).apply("costPerGbTransfer"));
        BigDecimal messaging = read.apply(CostItem::messagesMillions).apply("messagesMillions")
                .multiply(read.apply(CostItem::costPerMillionMessages).apply("costPerMillionMessages"));
        BigDecimal managed = read.apply(CostItem::managedServiceCost).apply("managedServiceCost");
        BigDecimal fixed = read.apply(CostItem::fixedCost).apply("fixedCost");
        BigDecimal variable = read.apply(CostItem::variableCost).apply("variableCost");
        BigDecimal total = compute.add(storage).add(transfer).add(messaging).add(managed).add(fixed).add(variable);
        return new ComponentCost(c.id(), c.name(), c.category(), instances, compute, storage, transfer, messaging, managed,
                fixed, variable, total, BigDecimal.ZERO);
    }

    private static BigDecimal validated(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value.signum() < 0 || value.precision() - value.scale() > 15) {
            throw DomainException.invalid("invalid-amount", "Amounts must be positive and realistic");
        }
        return value;
    }

    /** Only usage-based costs grow; instances, managed services and fixed costs stay constant. */
    private static List<ProjectionPoint> projection(BigDecimal constant, BigDecimal usage, CostParameters p) {
        BigDecimal factor = BigDecimal.ONE.add(p.monthlyGrowthPercent().divide(HUNDRED, PRECISION));
        BigDecimal current = usage;
        BigDecimal accumulated = BigDecimal.ZERO;
        List<ProjectionPoint> points = new ArrayList<>();
        for (int month = 1; month <= p.horizonMonths(); month++) {
            BigDecimal monthly = constant.add(current);
            accumulated = accumulated.add(monthly);
            points.add(new ProjectionPoint(month, money(monthly), money(accumulated)));
            current = current.multiply(factor, PRECISION);
        }
        return points;
    }

    private static List<ScalingCost> scaling(BigDecimal monthly, BigDecimal instances) {
        return List.of("1", "1.5", "2", "3", "5").stream().map(BigDecimal::new).map(factor -> {
            BigDecimal increase = instances.multiply(factor.subtract(BigDecimal.ONE));
            return new ScalingCost(factor, money(monthly.add(increase)), money(increase));
        }).toList();
    }

    private static BigDecimal sum(List<ComponentCost> costs, Function<ComponentCost, BigDecimal> value) {
        return costs.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal percentage(BigDecimal part, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO
                : part.multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_EVEN);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_EVEN);
    }
}
