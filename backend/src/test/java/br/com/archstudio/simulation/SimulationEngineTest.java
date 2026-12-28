package br.com.archstudio.simulation;

import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.simulation.domain.model.ComponentState;
import br.com.archstudio.simulation.domain.model.FaultType;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationConfig.Fault;
import br.com.archstudio.simulation.domain.model.SimulationResult;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.EventType;
import br.com.archstudio.simulation.domain.model.SimulationResult.Frame;
import br.com.archstudio.simulation.domain.model.SimulationResult.NodeFrame;
import br.com.archstudio.simulation.domain.service.SimulationEngine;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class SimulationEngineTest {

    private static final SimulationEngine.Observer NONE = observer(false);

    private static SimulationEngine.Observer observer(boolean cancelled) {
        return new SimulationEngine.Observer() {
            @Override
            public void frame(Frame frame, List<Event> events) {
            }

            @Override
            public boolean cancelled() {
                return cancelled;
            }
        };
    }

    private static SimulationConfig config(int seconds, double rps, Fault... faults) {
        return new SimulationConfig(seconds, rps, 42, 0, null, true, true, true, List.of(faults));
    }

    private static Fault fault(FaultType type, String component, int at, int duration, double magnitude) {
        return new Fault(type, component == null ? null : id(component), at, duration, magnitude);
    }

    private static SimulationResult run(ArchitectureModel model, SimulationConfig config) {
        return SimulationEngine.run(model, config, NONE);
    }

    private static NodeFrame at(SimulationResult r, int second, String component) {
        return r.frames().stream().filter(f -> f.second() == second).findFirst().orElseThrow().nodes().get(id(component));
    }

    private static Models chain(Object... edge) {
        return model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE", "capacityRps", 100, "latencyMs", 10)
                .add("b", "MICROSERVICE", "capacityRps", 100, "latencyMs", 10)
                .add("db", "POSTGRESQL", "capacityRps", 100, "latencyMs", 5, "recoveryStrategy", "FAILOVER")
                .link("web", "a", Protocol.REST).link("a", "b", Protocol.REST, edge).link("b", "db", Protocol.JDBC);
    }

    @Test
    void healthySystemStaysHealthy() {
        SimulationResult r = run(chain().build(), config(30, 20));
        assertThat(r.summary().availability()).isEqualTo(100);
        assertThat(r.summary().affectedComponents()).isZero();
        assertThat(r.events()).isEmpty();
        assertThat(r.frames()).hasSize(31);
    }

    @Test
    void failureClimbsOneHopPerSecondAndRecovers() {
        SimulationResult r = run(chain().build(), config(60, 20, fault(FaultType.COMPONENT_DOWN, "db", 10, 10, 0)));

        assertThat(at(r, 10, "db").state()).isEqualTo(ComponentState.UNAVAILABLE);
        assertThat(at(r, 10, "a").state()).isEqualTo(ComponentState.HEALTHY);
        assertThat(at(r, 11, "b").state()).isEqualTo(ComponentState.UNAVAILABLE);
        assertThat(at(r, 12, "a").state()).isEqualTo(ComponentState.UNAVAILABLE);
        assertThat(at(r, 21, "db").state()).as("failover takes 5 seconds").isEqualTo(ComponentState.RECOVERING);
        assertThat(at(r, 60, "a").state()).isEqualTo(ComponentState.HEALTHY);
        assertThat(r.events()).extracting(Event::type).contains(EventType.FAULT_STARTED, EventType.FAULT_ENDED,
                EventType.RECOVERY_STARTED, EventType.RECOVERY_COMPLETED);
        assertThat(r.summary().availability()).isBetween(75d, 95d);
        assertThat(r.summary().recoverySeconds()).isNotNull();
    }

    @Test
    void fallbackContainsTheCascade() {
        SimulationResult r = run(chain("fallback", true).build(), config(40, 20, fault(FaultType.COMPONENT_DOWN, "db", 10, 0, 0)));
        assertThat(at(r, 30, "b").state()).isEqualTo(ComponentState.UNAVAILABLE);
        assertThat(at(r, 30, "a").state()).isEqualTo(ComponentState.DEGRADED);
        assertThat(r.summary().availability()).isEqualTo(100);
        assertThat(r.events()).extracting(Event::type).contains(EventType.FALLBACK_ACTIVE);
    }

    @Test
    void circuitBreakerOpensProbesAndCloses() {
        SimulationResult r = run(chain("circuitBreaker", true).build(), config(90, 20, fault(FaultType.COMPONENT_DOWN, "b", 10, 15, 0)));
        assertThat(r.events()).extracting(Event::type)
                .contains(EventType.BREAKER_OPENED, EventType.BREAKER_HALF_OPEN, EventType.BREAKER_CLOSED);
        Frame open = r.frames().get(15);
        assertThat(open.openBreakers()).containsExactly(id("a>bREST"));
        assertThat(open.nodes().get(id("b")).rps()).as("an open breaker sends no traffic").isZero();
        assertThat(at(r, 90, "a").state()).isEqualTo(ComponentState.HEALTHY);
    }

    @Test
    void retriesAmplifyLoadOnAFailingComponent() {
        ArchitectureModel m = chain("retryAttempts", 3).build();
        Fault down = fault(FaultType.COMPONENT_DOWN, "b", 5, 0, 0);
        double with = at(run(m, config(20, 20, down)), 15, "b").rps();
        double without = at(run(m, new SimulationConfig(20, 20, 1, 0, null, false, true, true, List.of(down))), 15, "b").rps();
        assertThat(without).isEqualTo(20);
        assertThat(with).isEqualTo(80);
    }

    @Test
    void retriesDoNotHideADependencyThatIsDown() {
        ArchitectureModel model = model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE").add("b", "MICROSERVICE")
                .link("web", "a", Protocol.REST, "retryAttempts", 3)
                .link("a", "b", Protocol.REST, "retryAttempts", 3, "callsPerRequest", 0.1).build();
        SimulationResult r = run(model, config(20, 100, fault(FaultType.COMPONENT_DOWN, "b", 0, 0, 0)));
        assertThat(at(r, 20, "a").errorRate()).isEqualTo(0.1);
        assertThat(r.frames().getLast().errorRate()).as("one request in ten needs b").isEqualTo(0.1);
        assertThat(at(r, 20, "b").rps()).as("each failed call is tried four times").isGreaterThan(40);
    }

    @Test
    void retriesUseMoreCapacityButDoNotCreateIt() {
        SimulationConfig config = config(60, 110);
        for (int retries : new int[]{0, 2}) {
            ArchitectureModel model = model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE").add("b", "MICROSERVICE", "capacityRps", 100)
                    .link("web", "a", Protocol.REST).link("a", "b", Protocol.REST, "retryAttempts", retries).build();
            SimulationResult r = run(model, config);
            assertThat(at(r, 60, "a").errorRate()).as("only 100 of 110 fit, with %d retries", retries).isCloseTo(1 - 100 / 110d, within(0.005));
            assertThat(at(r, 60, "b").rps()).isGreaterThan(retries == 0 ? 109 : 150);
        }
    }

    @Test
    void trafficSpikeOverloadsAndScalingOutSolvesIt() {
        ArchitectureModel m = chain().build();
        Fault spike = fault(FaultType.TRAFFIC_SPIKE, null, 5, 20, 8);
        SimulationResult overloaded = run(m, config(20, 20, spike));
        assertThat(at(overloaded, 10, "a").state()).isEqualTo(ComponentState.OVERLOADED);
        assertThat(at(overloaded, 10, "a").utilization()).isEqualTo(1.6);

        SimulationResult scaled = run(m, config(20, 20, spike, fault(FaultType.SCALE_OUT, "a", 0, 0, 3),
                fault(FaultType.SCALE_OUT, "b", 0, 0, 3), fault(FaultType.SCALE_OUT, "db", 0, 0, 3)));
        assertThat(at(scaled, 10, "a").replicas()).isEqualTo(4);
        assertThat(scaled.summary().availability()).isEqualTo(100);
    }

    @Test
    void queueAccumulatesWhileConsumersAreGoneAndDrainsLater() {
        ArchitectureModel m = model().add("api", "MICROSERVICE").add("q", "RABBITMQ").add("w", "WORKER", "consumerRate", 100)
                .link("api", "q", Protocol.MESSAGING).link("q", "w", Protocol.MESSAGING).build();
        SimulationResult r = run(m, config(60, 50, fault(FaultType.CONSUMER_LOSS, "q", 10, 10, 0)));
        assertThat(r.summary().maxBacklog()).isEqualTo(500);
        assertThat(r.frames().getLast().backlog()).isZero();

        SimulationResult injected = run(m, config(30, 50, fault(FaultType.MESSAGE_ACCUMULATION, "q", 5, 0, 1000)));
        assertThat(injected.summary().maxBacklog()).isGreaterThan(900);
        assertThat(injected.frames().getLast().backlog()).isZero();
    }

    @Test
    void fullQueueLosesMessages() {
        ArchitectureModel m = model().add("api", "MICROSERVICE").add("q", "RABBITMQ", "maxQueueDepth", 100).add("w", "WORKER", "consumerRate", 10)
                .link("api", "q", Protocol.MESSAGING).link("q", "w", Protocol.MESSAGING).build();
        SimulationResult r = run(m, config(30, 50));
        assertThat(r.summary().lostMessages()).isPositive();
        assertThat(r.events()).extracting(Event::type).contains(EventType.QUEUE_FULL);
        assertThat(at(r, 30, "q").state()).isEqualTo(ComponentState.OVERLOADED);
    }

    @Test
    void losingTheCacheMovesTheLoadToTheDatabase() {
        ArchitectureModel m = model().add("api", "MICROSERVICE").add("cache", "REDIS", "cacheHitRatio", 0.9)
                .add("db", "POSTGRESQL", "capacityRps", 50).link("api", "cache", Protocol.TCP).link("api", "db", Protocol.JDBC).build();
        SimulationResult r = run(m, config(30, 100, fault(FaultType.CACHE_DOWN, "cache", 10, 0, 0)));
        assertThat(at(r, 5, "db").rps()).isEqualTo(10);
        assertThat(at(r, 20, "db").rps()).isEqualTo(100);
        assertThat(at(r, 20, "db").state()).isEqualTo(ComponentState.OVERLOADED);
    }

    @Test
    void remainingFaultsChangeTheExpectedState() {
        ArchitectureModel m = chain().build();
        assertThat(at(run(m, config(20, 60, fault(FaultType.CPU_SATURATION, "a", 5, 0, 0.5))), 15, "a").state()).isEqualTo(ComponentState.OVERLOADED);
        assertThat(at(run(m, config(40, 20, fault(FaultType.MEMORY_SATURATION, "a", 5, 20, 1))), 24, "a").utilization()).isGreaterThan(1);
        assertThat(at(run(m, config(20, 20, fault(FaultType.LATENCY_INCREASE, "b", 5, 0, 10))), 15, "b").state()).isEqualTo(ComponentState.DEGRADED);
        assertThat(at(run(m, config(20, 20, fault(FaultType.REPLICA_LOSS, "b", 5, 0, 1))), 15, "b").state()).isEqualTo(ComponentState.UNAVAILABLE);
        assertThat(run(m, config(20, 20, fault(FaultType.CIRCUIT_OPEN, "b", 5, 0, 0))).frames().getLast().openBreakers()).hasSize(1);
        assertThat(at(run(m, config(60, 20, fault(FaultType.COMPONENT_DOWN, "b", 5, 0, 0), fault(FaultType.RECOVER, "b", 10, 0, 0))), 60, "b").state())
                .isEqualTo(ComponentState.HEALTHY);
        SimulationResult ramp = run(m, config(20, 20, fault(FaultType.TRAFFIC_INCREASE, null, 0, 10, 3)));
        assertThat(ramp.frames().get(5).requestRps()).isEqualTo(40);
        assertThat(ramp.frames().get(20).requestRps()).isEqualTo(60);
    }

    @Test
    void timeoutLimitsWaitingAndCountsAsFailure() {
        SimulationResult r = run(chain("timeoutMs", 50).build(), config(20, 20, fault(FaultType.LATENCY_INCREASE, "b", 5, 0, 100)));
        assertThat(r.frames().get(15).errorRate()).isEqualTo(1);
        assertThat(r.frames().get(15).latencyMs()).isLessThan(100);
    }

    @Test
    void sameSeedReproducesTheRunAndAnotherSeedDoesNot() {
        ArchitectureModel m = Models.template("ecommerce");
        UUID target = m.components().stream().filter(c -> c.name().equals("Orders DB")).findFirst().orElseThrow().id();
        var faults = List.of(new Fault(FaultType.COMPONENT_DOWN, target, 10, 20, 0));
        var one = new SimulationConfig(120, 500, 7, 20, 100d, true, true, true, faults);
        var other = new SimulationConfig(120, 500, 8, 20, 100d, true, true, true, faults);
        assertThat(run(m, one)).isEqualTo(run(m, one));
        assertThat(run(m, one).frames()).isNotEqualTo(run(m, other).frames());
    }

    @Test
    void cyclicModelsAreSupportedAndEveryTemplateRuns() {
        Models.LIBRARY.templates().forEach(t -> {
            SimulationResult r = run(t.model(), config(30, 50));
            assertThat(r.frames()).as(t.id()).isNotEmpty().allSatisfy(f -> assertThat(f.latencyMs()).isFinite());
        });
    }

    @Test
    void limitsAndCancellation() {
        assertThatThrownBy(() -> config(5000, 1)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> config(10, 1, fault(FaultType.CPU_SATURATION, "a", 0, 0, 3))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> config(10, 1, fault(FaultType.COMPONENT_DOWN, null, 0, 0, 0))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> run(chain().build(), config(10, 1, fault(FaultType.COMPONENT_DOWN, "ghost", 0, 0, 0))))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> run(ArchitectureModel.empty(), config(10, 1))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> SimulationEngine.run(chain().build(), config(10, 1), observer(true))).isInstanceOf(CancellationException.class);
    }

    @Test
    void longRunsAreSampledToLimitTheOutput() {
        Models big = model().add("n0", "MICROSERVICE");
        for (int i = 1; i < 300; i++) {
            big.add("n" + i, "MICROSERVICE").link("n0", "n" + i, Protocol.REST);
        }
        SimulationResult r = run(big.build(), config(1800, 10));
        assertThat((long) r.frames().size() * 300).isLessThan(31_000);
        assertThat(r.frames().getLast().second()).isEqualTo(1800);
    }
}
