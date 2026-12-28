package br.com.archstudio.capacity;

import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.capacity.domain.model.CapacityResult;
import br.com.archstudio.capacity.domain.model.CapacityResult.CapacitySource;
import br.com.archstudio.capacity.domain.model.CapacityResult.QueueModel;
import br.com.archstudio.capacity.domain.service.CapacityCalculator;
import br.com.archstudio.capacity.domain.service.QueueingMath;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.Protocol;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class CapacityCalculatorTest {

    private static CapacityParameters load(double rps, Map<java.util.UUID, CapacityParameters.Override> overrides) {
        return new CapacityParameters(rps, 0, 0, 100, null, null, 10, 40, 2, 5, 10, 50, 1000, 0.7, 0, 12, overrides);
    }

    @Test
    void erlangCMatchesTheKnownSingleServerResult() {
        // M/M/1: Wq = ρ / (μ - λ) = 0.8 / (10 - 8) = 0.4 s
        assertThat(QueueingMath.erlangCWait(8, 1, 10).orElseThrow()).isCloseTo(0.4, within(1e-9));
        // M/M/2 with a = 1, ρ = 0.5: C = 1/3, Wq = (1/3) / (2μ - λ)
        assertThat(QueueingMath.erlangCWait(10, 2, 10).orElseThrow()).isCloseTo(1.0 / 30, within(1e-9));
    }

    @Test
    void refusesQueueFormulasOutsideTheirAssumptions() {
        assertThat(QueueingMath.erlangCWait(10, 1, 10)).isEmpty();
        assertThat(QueueingMath.erlangCWait(20, 1, 10)).isEmpty();
        CapacityResult r = CapacityCalculator.calculate(model().add("api", "MICROSERVICE", "capacityRps", 50)
                .add("db", "MYSQL").link("api", "db", Protocol.JDBC).build(), load(100, Map.of()));
        var api = r.components().getFirst();
        assertThat(api.utilization()).isEqualTo(2);
        assertThat(api.queueModel()).isEqualTo(QueueModel.UNSTABLE);
        assertThat(api.waitMs()).isNull();
        assertThat(api.concurrentRequests()).isNull();
        assertThat(api.throughputRps()).as("cannot exceed the capacity").isEqualTo(50);
    }

    @Test
    void recommendsReplicasForTheTargetUtilisation() {
        assertThat(QueueingMath.serversFor(100, 50, 0.7)).isEqualTo(3);
        assertThat(QueueingMath.serversFor(70, 100, 0.7)).isEqualTo(1);
        assertThat(QueueingMath.serversFor(0, 100, 0.7)).isEqualTo(1);
    }

    @Test
    void littlesLawConnectsArrivalAndResponseTime() {
        CapacityResult r = CapacityCalculator.calculate(model().add("api", "MICROSERVICE", "capacityRps", 200, "latencyMs", 50)
                .add("db", "MYSQL").link("api", "db", Protocol.JDBC).build(), load(100, Map.of()));
        var api = r.components().getFirst();
        assertThat(api.concurrentRequests()).isCloseTo(100 * api.responseMs() / 1000, within(0.01));
    }

    @Test
    void bottleneckLimitsTheSustainableRate() {
        var m = model().add("web", "WEB_APPLICATION").add("api", "MICROSERVICE", "capacityRps", 1000)
                .add("db", "POSTGRESQL", "capacityRps", 200).link("web", "api", Protocol.REST)
                .link("api", "db", Protocol.JDBC, "callsPerRequest", 2).build();
        CapacityResult r = CapacityCalculator.calculate(m, load(50, Map.of()));

        assertThat(r.bottleneckId()).isEqualTo(id("db"));
        assertThat(r.maxSustainableRps()).isEqualTo(70); // 200 x 0.7 / 2
        CapacityResult scaled = CapacityCalculator.calculate(m, load(50, Map.of(id("db"), new CapacityParameters.Override(4, null))));
        assertThat(scaled.maxSustainableRps()).isEqualTo(280);
    }

    @Test
    void backlogGrowsOnlyWhenConsumersAreSlower() {
        var m = model().add("api", "MICROSERVICE").add("q", "RABBITMQ", "maxQueueDepth", 600).add("w", "WORKER", "consumerRate", 40)
                .link("api", "q", Protocol.MESSAGING).link("q", "w", Protocol.MESSAGING).build();
        var slow = CapacityCalculator.calculate(m, load(100, Map.of())).queues().getFirst();
        assertThat(slow.growthPerSecond()).isEqualTo(60);
        assertThat(slow.secondsUntilFull()).isEqualTo(10);
        assertThat(slow.recommendedConsumers()).isEqualTo(4);
        var fast = CapacityCalculator.calculate(m, load(30, Map.of())).queues().getFirst();
        assertThat(fast.growthPerSecond()).isZero();
        assertThat(fast.secondsUntilFull()).isNull();
    }

    @Test
    void derivesTrafficNetworkAndStorage() {
        var p = new CapacityParameters(null, 1000, 9, 1000, null, null, 100, 400, 0, 10, 0, 50, 500, 0.7, 0.5, 3, Map.of());
        assertThat(p.entryRps()).isEqualTo(100); // N / (R + Z)
        CapacityResult r = CapacityCalculator.calculate(model().add("a", "MICROSERVICE").add("b", "MICROSERVICE")
                .link("a", "b", Protocol.REST).build(), p);
        assertThat(r.offeredRps()).as("half of the requests fail and are retried").isEqualTo(200);
        assertThat(r.network().ingressMbps()).isEqualTo(160);
        assertThat(r.network().egressMbps()).isEqualTo(640);
        assertThat(r.storage().projection()).extracting(CapacityResult.StoragePoint::totalGb).containsExactly(300d, 600d, 900d);
        assertThat(r.storage().monthsUntilFull()).isEqualTo(2);
        assertThat(r.components().getFirst().source()).isEqualTo(CapacitySource.DERIVED);
    }

    @Test
    void validatesParameters() {
        assertThatThrownBy(() -> load(-1, Map.of())).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new CapacityParameters(1d, 0, 0, 100, null, 2d, 0, 0, 0, 0, 0, 1, 0, 0.7, 0, 1, null))
                .isInstanceOf(DomainException.class);
    }
}
