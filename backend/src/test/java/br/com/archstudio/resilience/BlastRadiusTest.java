package br.com.archstudio.resilience;

import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.resilience.domain.model.BlastRadius.Reason;
import br.com.archstudio.resilience.domain.model.BlastRadius.RiskType;
import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.service.BlastRadiusCalculator;
import br.com.archstudio.resilience.domain.service.PolicyApplier;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.simulation.domain.model.FaultType;
import br.com.archstudio.simulation.domain.model.ImpactLevel;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationConfig.Fault;
import br.com.archstudio.simulation.domain.model.SimulationResult;
import br.com.archstudio.simulation.domain.service.SimulationEngine;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;

class BlastRadiusTest {

    private static BlastRadius impact(ArchitectureModel m, double rps, Fault... faults) {
        var config = new SimulationConfig(60, rps, 1, 0, null, true, true, true, List.of(faults), true);
        var r = SimulationEngine.run(m, config, new SimulationEngine.Observer() {
            @Override
            public void frame(SimulationResult.Frame frame, List<SimulationResult.Event> events) {
            }

            @Override
            public boolean cancelled() {
                return false;
            }
        });
        return BlastRadiusCalculator.calculate(m, config, r.summary(), r.events());
    }

    private static Fault down(String name) {
        return new Fault(FaultType.COMPONENT_DOWN, id(name), 5, 0, 0);
    }

    private static Models shop(Object... notification) {
        return model().add("web", "WEB_APPLICATION").add("checkout", "MICROSERVICE", "businessFlow", "Buy, Track", "criticality", "CRITICAL")
                .add("payment", "MICROSERVICE", "businessFlow", "Buy").add("notify", "MICROSERVICE").add("search", "MICROSERVICE", "businessFlow", "Browse")
                .link("web", "checkout", Protocol.REST).link("web", "search", Protocol.REST).link("checkout", "payment", Protocol.REST)
                .link("payment", "notify", Protocol.REST, notification);
    }

    @Test
    void explainsWhereTheFailureStartedAndHowFarItWent() {
        var b = impact(shop().build(), 20, down("notify"));
        assertThat(b.originIds()).containsExactly(id("notify"));
        assertThat(b.directIds()).containsExactly(id("payment"));
        assertThat(b.indirectIds()).containsExactlyInAnyOrder(id("web"), id("checkout"));
        assertThat(b.impactedShare()).isEqualTo(80);
        assertThat(b.paths()).containsExactly(List.of(id("notify"), id("payment"), id("checkout"), id("web")));
        assertThat(b.firstImpact().get(id("payment"))).isLessThan(b.firstImpact().get(id("web")));
        assertThat(b.flows()).filteredOn(BlastRadius.Flow::compromised).extracting(BlastRadius.Flow::name).containsExactly("Buy", "Track");
        assertThat(b.risks()).extracting(BlastRadius.Risk::type).contains(RiskType.CRITICAL_COMPONENT_DOWN,
                RiskType.FLOW_COMPROMISED, RiskType.NO_SPARE_INSTANCE, RiskType.NOT_RECOVERED);
    }

    @Test
    void recommendationsReduceTheReachWhenApplied() {
        var m = shop().build();
        var before = impact(m, 20, down("notify"));
        assertThat(before.recommendations()).extracting(BlastRadius.Recommendation::reason)
                .contains(Reason.CALLER_HAS_NO_ALTERNATIVE, Reason.ORIGIN_HAS_ONE_INSTANCE, Reason.CALLER_KEEPS_CALLING);
        var improved = PolicyApplier.apply(m, before.recommendations().stream().map(BlastRadius.Recommendation::policy).toList());
        var after = impact(improved, 20, down("notify"));
        assertThat(after.impactedShare()).isLessThan(before.impactedShare());
        assertThat(after.levels().get(id("checkout"))).isEqualTo(ImpactLevel.OPERATIONAL);
        assertThat(after.protections()).filteredOn(BlastRadius.Protection::acted).extracting(BlastRadius.Protection::pattern)
                .contains(ResiliencePattern.FALLBACK, ResiliencePattern.FAILOVER);
    }

    @Test
    void withoutDeclaredFlowsTheEntryPointsAreUsed() {
        var m = model().add("web", "WEB_APPLICATION").add("api", "MICROSERVICE").link("web", "api", Protocol.REST).build();
        var b = impact(m, 10, down("api"));
        assertThat(b.flows()).singleElement().satisfies(f -> {
            assertThat(f.derived()).isTrue();
            assertThat(f.level()).isEqualTo(ImpactLevel.UNAVAILABLE);
            assertThat(f.causes()).containsExactly(id("api"));
        });
    }

    @Test
    void connectionAndTrafficFailuresHaveNoOriginComponent() {
        UUID edge = id("payment>notifyREST");
        var hanging = impact(shop("retryAttempts", 1, "timeoutMs", 200).build(), 20, new Fault(FaultType.CONNECTION_TIMEOUT, null, 5, 0, 0, edge, null));
        assertThat(hanging.originIds()).isEmpty();
        assertThat(hanging.originConnections()).containsExactly(edge);
        assertThat(hanging.directIds()).containsExactly(id("payment"));
        assertThat(hanging.recommendations()).extracting(BlastRadius.Recommendation::reason).contains(Reason.REPEATED_OPERATIONS);
        assertThat(hanging.protections()).anySatisfy(p -> {
            assertThat(p.pattern()).isEqualTo(ResiliencePattern.TIMEOUT);
            assertThat(p.acted()).isTrue();
        });

        var busy = model().add("web", "WEB_APPLICATION").add("api", "MICROSERVICE", "capacityRps", 50).link("web", "api", Protocol.REST).build();
        var spike = impact(busy, 20, new Fault(FaultType.TRAFFIC_SPIKE, null, 5, 20, 5));
        assertThat(spike.directIds()).containsExactly(id("api"));
        assertThat(spike.recommendations()).extracting(r -> r.policy().pattern())
                .contains(ResiliencePattern.AUTOSCALING, ResiliencePattern.RATE_LIMITING);
    }

    @Test
    void messagingFailuresSuggestMessagingMechanisms() {
        var m = model().add("web", "WEB_APPLICATION").add("orders", "MICROSERVICE").add("bus", "RABBITMQ", "maxQueueDepth", 50)
                .add("mail", "MESSAGE_CONSUMER", "consumerRate", 25).link("web", "orders", Protocol.REST)
                .link("orders", "bus", Protocol.MESSAGING).link("bus", "mail", Protocol.MESSAGING).build();
        var poisoned = impact(m, 20, new Fault(FaultType.PROCESSING_FAILURE, id("mail"), 5, 0, 0.6));
        assertThat(poisoned.recommendations()).extracting(r -> r.policy().pattern())
                .contains(ResiliencePattern.DEAD_LETTER_QUEUE, ResiliencePattern.BACKPRESSURE, ResiliencePattern.IDEMPOTENCY);
        assertThat(poisoned.risks()).extracting(BlastRadius.Risk::type).contains(RiskType.MESSAGES_LOST, RiskType.DUPLICATED_OPERATIONS);
        var broker = impact(m, 20, down("bus"));
        assertThat(broker.recommendations()).extracting(BlastRadius.Recommendation::reason).contains(Reason.PUBLISHER_GIVES_UP);
    }

    @Test
    void zonesDefineTheOriginAndUnknownPlacementIsARisk() {
        var m = model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE", "zone", "z1").add("b", "MICROSERVICE")
                .link("web", "a", Protocol.REST).link("a", "b", Protocol.REST).build();
        var b = impact(m, 10, new Fault(FaultType.ZONE_DOWN, null, 5, 0, 0, null, "Z1"));
        assertThat(b.originIds()).containsExactly(id("a"));
        assertThat(b.risks()).anySatisfy(r -> {
            assertThat(r.type()).isEqualTo(RiskType.MISSING_INFORMATION);
            assertThat(r.componentIds()).containsExactly(id("b"));
        });
    }
}
