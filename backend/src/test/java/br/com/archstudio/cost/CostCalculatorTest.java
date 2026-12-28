package br.com.archstudio.cost;

import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.cost.domain.model.CostParameters.CostItem;
import br.com.archstudio.cost.domain.model.CostResult;
import br.com.archstudio.cost.domain.service.CostCalculator;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CostCalculatorTest {

    private static final BigDecimal TEN = BigDecimal.TEN;

    private static CostParameters parameters(int months, BigDecimal growth, Map<java.util.UUID, CostItem> items) {
        return new CostParameters("BRL", TEN, growth, months, items);
    }

    @Test
    void addsEveryKindOfCostExactly() {
        CostResult r = CostCalculator.calculate(model()
                .add("api", "MICROSERVICE", "replicas", 3, "costPerHour", 0.1, "hoursPerMonth", 100)
                .add("db", "POSTGRESQL", "storageGb", 50, "costPerGbMonth", 0.2, "transferGb", 10, "costPerGbTransfer", 0.1,
                        "managedServiceCost", 5, "fixedCost", 1, "variableCost", 2)
                .add("q", "AMAZON_SQS", "messagesMillions", 4, "costPerMillionMessages", 0.5)
                .add("free", "WEB_APPLICATION").build(), parameters(1, null, Map.of()));

        assertThat(r.monthly()).isEqualByComparingTo("61.00"); // 30 + 19 + 2 + shared 10
        assertThat(r.annual()).isEqualByComparingTo("732.00");
        assertThat(r.unpriced()).containsExactly(id("free"));
        assertThat(r.categories()).extracting(CostResult.CategoryCost::category).containsExactly("APPLICATION", "DATA", "SHARED", "MESSAGING");
        assertThat(r.components().getFirst().percentage()).isEqualByComparingTo("49.18");
    }

    @Test
    void usesDecimalArithmetic() {
        CostResult r = CostCalculator.calculate(model().add("a", "MICROSERVICE", "fixedCost", 0.1).add("b", "MICROSERVICE", "fixedCost", 0.2)
                .build(), new CostParameters("USD", null, null, 1, null));
        assertThat(r.monthly()).isEqualTo(new BigDecimal("0.30"));
    }

    @Test
    void itemsOverrideTheModelAndFullMonthIsTheDefault() {
        var item = new CostItem(2, BigDecimal.ONE, null, null, null, null, null, null, null, null, null, null);
        CostResult r = CostCalculator.calculate(model().add("api", "MICROSERVICE", "replicas", 9, "costPerHour", 5).build(),
                parameters(1, null, Map.of(id("api"), item)));
        assertThat(r.monthly()).isEqualByComparingTo("1470"); // 2 x 1 x 730 + 10
    }

    @Test
    void onlyUsageGrowsAndOnlyInstancesScale() {
        CostResult r = CostCalculator.calculate(model().add("a", "MICROSERVICE", "costPerHour", 1, "hoursPerMonth", 100, "variableCost", 100)
                .build(), parameters(3, TEN, Map.of()));
        assertThat(r.projection()).extracting(p -> p.monthly().toPlainString()).containsExactly("210.00", "220.00", "231.00");
        assertThat(r.projection().getLast().accumulated()).isEqualByComparingTo("661.00");
        assertThat(r.scaling()).filteredOn(s -> s.factor().intValue() == 2).singleElement()
                .satisfies(s -> assertThat(s.monthly()).isEqualByComparingTo("310"));
    }

    @Test
    void rejectsInvalidCurrencyAndNegativeAmounts() {
        assertThatThrownBy(() -> new CostParameters("reais", null, null, 1, null)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new CostParameters("BRL", BigDecimal.valueOf(-1), null, 1, null)).isInstanceOf(DomainException.class);
    }
}
