package br.com.archstudio.simulation;

import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.simulation.domain.model.ComponentState;
import br.com.archstudio.simulation.domain.model.FaultType;
import br.com.archstudio.simulation.domain.model.ImpactLevel;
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

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** One test per rule of docs/resilience/patterns: what each mechanism does, and what it does not guarantee. */
class ExplicitPatternsTest {

    private static final SimulationEngine.Observer NONE = new SimulationEngine.Observer() {
        @Override
        public void frame(Frame frame, List<Event> events) {
        }

        @Override
        public boolean cancelled() {
            return false;
        }
    };

    private static SimulationResult run(ArchitectureModel model, int seconds, double rps, Fault... faults) {
        return SimulationEngine.run(model, new SimulationConfig(seconds, rps, 42, 0, null, true, true, true,
                List.of(faults), true), NONE);
    }

    private static Fault down(String component, int at, int duration) {
        return new Fault(FaultType.COMPONENT_DOWN, id(component), at, duration, 0);
    }

    private static Fault at(FaultType type, String component, double magnitude) {
        return new Fault(type, id(component), 5, 0, magnitude);
    }

    private static Fault on(FaultType type, UUID connection, String location) {
        return new Fault(type, null, 5, 0, 0, connection, location);
    }

    private static NodeFrame at(SimulationResult r, int second, String component) {
        return r.frames().stream().filter(f -> f.second() == second).findFirst().orElseThrow().nodes().get(id(component));
    }

    private static Models services(Object[] caller, Object[] target, Object... edge) {
        return model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE", caller).add("b", "MICROSERVICE", target)
                .link("web", "a", Protocol.REST).link("a", "b", Protocol.REST, edge);
    }

    private static Object[] props(Object... values) {
        return values;
    }

    private static List<EventType> types(SimulationResult r) {
        return r.events().stream().map(Event::type).toList();
    }

    @Test
    void circuitBreakerStopsWaitingButKeepsTheFunctionUnavailableWithoutFallback() {
        var slow = at(FaultType.LATENCY_INCREASE, "b", 1000);
        Object[] caller = props("capacityRps", 100, "latencyMs", 10);
        Object[] target = props("capacityRps", 100, "latencyMs", 10);
        var plain = run(services(caller, target, "timeoutMs", 2000).build(), 40, 50, slow);
        var breaker = run(services(caller, target, "timeoutMs", 2000, "circuitBreaker", true).build(), 40, 50, slow);
        var fallback = run(services(caller, target, "timeoutMs", 2000, "circuitBreaker", true, "fallback", true).build(), 40, 50, slow);

        assertThat(at(breaker, 14, "a").latencyMs()).isLessThan(at(plain, 14, "a").latencyMs() / 10);
        assertThat(at(breaker, 14, "a").errorRate()).as("the breaker alone does not answer the request").isEqualTo(1);
        assertThat(at(fallback, 14, "a").errorRate()).isZero();
        assertThat(at(fallback, 14, "a").level()).isEqualTo(ImpactLevel.DEGRADED);
    }

    @Test
    void slowDependenciesHoldThreadsAndTheBulkheadLimitsHowMany() {
        var slow = at(FaultType.LATENCY_INCREASE, "b", 50);
        Object[] caller = props("capacityRps", 100, "latencyMs", 10);
        Object[] target = props("latencyMs", 10);
        var open = run(services(caller, target).build(), 30, 60, slow);
        var isolated = run(services(caller, target, "bulkhead", true, "bulkheadShare", 0.3, "fallback", true).build(), 30, 60, slow);
        assertThat(at(open, 25, "a").utilization()).as("threads are waiting instead of working").isGreaterThan(1);
        assertThat(at(isolated, 25, "a").utilization()).isLessThan(1);
        assertThat(at(isolated, 25, "a").errorRate()).isZero();
    }

    @Test
    void timeoutBoundsTheWaitOfACallThatNeverAnswers() {
        UUID edge = id("a>bREST");
        var none = run(services(props("latencyMs", 10), props("latencyMs", 10)).build(), 20, 10, on(FaultType.CONNECTION_TIMEOUT, edge, null));
        var bounded = run(services(props("latencyMs", 10), props("latencyMs", 10), "timeoutMs", 500).build(), 20, 10, on(FaultType.CONNECTION_TIMEOUT, edge, null));
        assertThat(at(none, 15, "a").latencyMs()).isGreaterThan(29_000);
        assertThat(at(bounded, 15, "a").latencyMs()).isBetween(500d, 600d);
        assertThat(at(bounded, 15, "a").errorRate()).isEqualTo(1);
        assertThat(at(bounded, 15, "b").level()).as("the target itself is fine").isEqualTo(ImpactLevel.OPERATIONAL);
    }

    @Test
    void backoffAndJitterSpreadTheRetryStorm() {
        var fault = down("b", 5, 0);
        Object[] any = props("latencyMs", 10);
        double storm = at(run(services(any, any, "retryAttempts", 3).build(), 20, 10, fault), 15, "b").rps();
        double backoff = at(run(services(any, any, "retryAttempts", 3, "backoffMs", 500).build(), 20, 10, fault), 15, "b").rps();
        double jitter = at(run(services(any, any, "retryAttempts", 3, "backoffMs", 500, "backoffJitter", true).build(), 20, 10, fault), 15, "b").rps();
        assertThat(storm).isEqualTo(40);
        assertThat(backoff).isLessThan(storm);
        assertThat(jitter).isLessThan(backoff).isGreaterThan(10);
    }

    @Test
    void rateLimitRefusesTheExcessAndKeepsTheComponentAlive() {
        Object[] target = props("capacityRps", 100, "latencyMs", 10);
        var free = run(services(props(), target).build(), 20, 300);
        var limited = run(services(props(), props("capacityRps", 100, "latencyMs", 10, "rateLimiting", true, "rateLimitRps", 80)).build(), 20, 300);
        assertThat(at(free, 10, "b").level()).isEqualTo(ImpactLevel.HIGH_RISK);
        assertThat(at(limited, 10, "b").utilization()).isEqualTo(0.8);
        assertThat(at(limited, 10, "b").errorRate()).as("the refused requests are still errors for the caller").isGreaterThan(0.7);
        assertThat(limited.summary().rejectedRequests()).isPositive();
        assertThat(free.summary().rejectedRequests()).isZero();
    }

    @Test
    void failoverNeedsASpareInstanceAndIsFasterWithHealthChecks() {
        var monitored = run(services(props(), props("replicas", 2, "recoveryStrategy", "FAILOVER", "healthCheck", true)).build(), 60, 10, down("b", 5, 40));
        var blind = run(services(props(), props("replicas", 2, "recoveryStrategy", "FAILOVER")).build(), 60, 10, down("b", 5, 40));
        var single = run(services(props(), props("replicas", 1, "recoveryStrategy", "FAILOVER", "healthCheck", true)).build(), 60, 10, down("b", 5, 40));
        assertThat(types(monitored)).contains(EventType.FAILOVER_COMPLETED);
        assertThat(at(monitored, 12, "b").level()).as("alive, but without any spare").isEqualTo(ImpactLevel.HIGH_RISK);
        assertThat(at(blind, 12, "b").level()).isEqualTo(ImpactLevel.UNAVAILABLE);
        assertThat(at(blind, 30, "b").level()).isEqualTo(ImpactLevel.HIGH_RISK);
        assertThat(types(single)).doesNotContain(EventType.FAILOVER_COMPLETED);
        assertThat(monitored.summary().availability()).isGreaterThan(blind.summary().availability())
                .isGreaterThan(single.summary().availability()).isLessThan(100);
        assertThat(at(monitored, 60, "b").level()).isEqualTo(ImpactLevel.OPERATIONAL);
        assertThat(at(monitored, 60, "b").replicas()).isEqualTo(2);
    }

    @Test
    void lostReplicasKeepReceivingTrafficUntilAHealthCheckRemovesThem() {
        var lost = new Fault(FaultType.REPLICA_LOSS, id("b"), 5, 20, 1);
        var blind = run(services(props(), props("replicas", 4)).build(), 40, 10, lost);
        var checked = run(services(props(), props("replicas", 4, "healthCheck", true)).build(), 40, 10, lost);
        assertThat(at(blind, 20, "b").errorRate()).isEqualTo(0.25);
        assertThat(at(checked, 6, "b").errorRate()).isEqualTo(0.25);
        assertThat(at(checked, 20, "b").errorRate()).isZero();
        assertThat(types(checked)).contains(EventType.REPLICAS_ISOLATED);
        assertThat(at(blind, 40, "b").errorRate()).isZero();
    }

    @Test
    void withoutLoadBalancingTheExtraReplicasDoNotAddCapacity() {
        var balanced = run(services(props(), props("replicas", 3, "capacityRps", 100, "loadBalancing", true)).build(), 10, 200);
        var direct = run(services(props(), props("replicas", 3, "capacityRps", 100, "loadBalancing", false)).build(), 10, 200);
        assertThat(at(balanced, 8, "b").level()).isEqualTo(ImpactLevel.OPERATIONAL);
        assertThat(at(direct, 8, "b").state()).isEqualTo(ComponentState.OVERLOADED);
    }

    @Test
    void autoscalingReactsAfterADelayUpToItsMaximum() {
        var r = run(services(props(), props("replicas", 1, "capacityRps", 100, "autoscaling", true, "maxReplicas", 3)).build(), 60, 150);
        assertThat(at(r, 10, "b").state()).isEqualTo(ComponentState.OVERLOADED);
        assertThat(at(r, 30, "b").replicas()).isEqualTo(3);
        assertThat(at(r, 30, "b").state()).isEqualTo(ComponentState.HEALTHY);
        var small = run(services(props(), props("replicas", 1, "capacityRps", 100, "autoscaling", true, "maxReplicas", 2)).build(), 60, 500);
        assertThat(at(small, 60, "b").state()).as("the maximum may not be enough").isEqualTo(ComponentState.OVERLOADED);
    }

    @Test
    void cachedReadsSurviveTheDataStore() {
        Object[] cached = props("cache", true, "cacheHitRatio", 0.8);
        var model = model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE", cached).add("db", "POSTGRESQL")
                .link("web", "a", Protocol.REST).link("a", "db", Protocol.JDBC).build();
        var r = run(model, 20, 100, down("db", 5, 0));
        assertThat(at(r, 2, "db").rps()).isEqualTo(20);
        assertThat(at(r, 15, "a").errorRate()).isEqualTo(0.2);
    }

    private static ArchitectureModel events(Object[] broker, Object[] consumer, boolean deadLetters, Object... edge) {
        var m = model().add("web", "WEB_APPLICATION").add("orders", "MICROSERVICE").add("kafka", "APACHE_KAFKA", broker)
                .add("mail", "MESSAGE_CONSUMER", consumer).link("web", "orders", Protocol.REST)
                .link("orders", "kafka", Protocol.EVENT, "retryAttempts", 3).link("kafka", "mail", Protocol.EVENT, edge);
        return (deadLetters ? m.add("dlq", "DEAD_LETTER_QUEUE").link("kafka", "dlq", Protocol.MESSAGING, "callsPerRequest", 0) : m).build();
    }

    @Test
    void deadLetterQueueKeepsPoisonedMessagesFromBlockingTheConsumer() {
        var failure = at(FaultType.PROCESSING_FAILURE, "mail", 0.5);
        var without = run(events(props(), props("consumerRate", 60), false), 60, 40, failure);
        var with = run(events(props(), props("consumerRate", 60), true), 60, 40, failure);
        assertThat(without.summary().maxBacklog()).isPositive();
        assertThat(without.summary().deadLettered()).isZero();
        assertThat(with.summary().maxBacklog()).isZero();
        assertThat(with.summary().deadLettered()).isPositive();
        assertThat(at(with, 30, "mail").level()).isEqualTo(ImpactLevel.DEGRADED);
    }

    @Test
    void idempotencyRemovesTheRiskOfRepeatedOperations() {
        var failure = at(FaultType.PROCESSING_FAILURE, "mail", 0.5);
        assertThat(run(events(props(), props("consumerRate", 100), true, "retryAttempts", 2), 30, 20, failure).summary().duplicates()).isPositive();
        assertThat(run(events(props(), props("consumerRate", 100, "idempotent", true), true, "retryAttempts", 2), 30, 20, failure)
                .summary().duplicates()).isZero();
        var hanging = on(FaultType.CONNECTION_TIMEOUT, id("a>bREST"), null);
        assertThat(run(services(props(), props(), "retryAttempts", 2, "timeoutMs", 100).build(), 20, 10, hanging).summary().duplicates()).isPositive();
        assertThat(run(services(props(), props("idempotent", true), "retryAttempts", 2, "timeoutMs", 100).build(), 20, 10, hanging).summary().duplicates()).isZero();
    }

    @Test
    void backpressureSlowsTheProducerInsteadOfLosingMessages() {
        var stop = at(FaultType.CONSUMER_LOSS, "mail", 0);
        var lossy = run(events(props("maxQueueDepth", 100), props("consumerRate", 100), false), 40, 20, stop);
        var held = run(events(props("maxQueueDepth", 100, "backpressure", true), props("consumerRate", 100), false), 40, 20, stop);
        assertThat(lossy.summary().lostMessages()).isPositive();
        assertThat(held.summary().lostMessages()).isZero();
        assertThat(at(held, 30, "orders").state()).isEqualTo(ComponentState.DEGRADED);
    }

    @Test
    void brokerOutageIsAbsorbedOnlyByProducersThatRetry() {
        var r = run(events(props(), props("consumerRate", 100), false), 60, 20, down("kafka", 5, 10));
        assertThat(r.summary().lostMessages()).isZero();
        assertThat(at(r, 10, "orders").errorRate()).as("publishing is asynchronous").isZero();
        assertThat(at(r, 10, "orders").state()).isEqualTo(ComponentState.DEGRADED);
        assertThat(at(r, 60, "orders").state()).isEqualTo(ComponentState.HEALTHY);
        var fragile = model().add("web", "WEB_APPLICATION").add("orders", "MICROSERVICE").add("kafka", "APACHE_KAFKA")
                .link("web", "orders", Protocol.REST).link("orders", "kafka", Protocol.EVENT).build();
        assertThat(run(fragile, 30, 20, down("kafka", 5, 10)).summary().lostMessages()).isPositive();
    }

    @Test
    void zoneFailureSparesComponentsInSeveralZonesAndFlagsTheUnknownOnes() {
        var m = model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE", "replicas", 2, "zone", "z1, z2", "healthCheck", true)
                .add("b", "MICROSERVICE", "zone", "Z1").add("c", "MICROSERVICE")
                .link("web", "a", Protocol.REST).link("a", "b", Protocol.REST, "fallback", true).link("a", "c", Protocol.REST).build();
        var r = run(m, 30, 10, on(FaultType.ZONE_DOWN, null, "z1"));
        assertThat(at(r, 20, "a").level()).as("one instance left").isEqualTo(ImpactLevel.HIGH_RISK);
        assertThat(at(r, 20, "b").level()).isEqualTo(ImpactLevel.UNAVAILABLE);
        assertThat(at(r, 20, "c").level()).isEqualTo(ImpactLevel.UNDETERMINED);
        assertThatThrownBy(() -> run(m, 30, 10, on(FaultType.REGION_DOWN, null, "eu"))).isInstanceOf(DomainException.class);
        var temporary = run(m, 60, 10, new Fault(FaultType.ZONE_DOWN, null, 5, 10, 0, null, "z1"));
        assertThat(at(temporary, 60, "b").level()).isEqualTo(ImpactLevel.OPERATIONAL);
        assertThat(at(temporary, 60, "c").level()).isEqualTo(ImpactLevel.OPERATIONAL);
    }

    @Test
    void partitionIsolatesAComponentThatIsStillRunning() {
        var m = services(props(), props(), "timeoutMs", 300).build();
        var r = run(m, 30, 10, new Fault(FaultType.NETWORK_PARTITION, id("b"), 5, 10, 0));
        assertThat(at(r, 10, "a").errorRate()).isEqualTo(1);
        assertThat(at(r, 10, "b").state()).isEqualTo(ComponentState.HEALTHY);
        assertThat(at(r, 10, "b").rps()).isZero();
        assertThat(at(r, 30, "a").errorRate()).isZero();
    }

    @Test
    void trafficOnComponentsWithoutCapacityIsUndetermined() {
        var r = run(services(props("capacityRps", 1000), props()).build(), 20, 10, new Fault(FaultType.TRAFFIC_SPIKE, null, 5, 10, 5));
        assertThat(at(r, 10, "b").level()).isEqualTo(ImpactLevel.UNDETERMINED);
        assertThat(at(r, 10, "a").level()).isEqualTo(ImpactLevel.OPERATIONAL);
        assertThat(r.summary().worstLevels()).containsEntry(id("b"), ImpactLevel.UNDETERMINED);
    }

    @Test
    void faultsMustPointAtSomethingThatExists() {
        var m = services(props(), props()).build();
        for (Fault f : List.of(on(FaultType.ZONE_DOWN, null, " "), on(FaultType.CONNECTION_TIMEOUT, null, null),
                on(FaultType.CONNECTION_TIMEOUT, UUID.randomUUID(), null), down("ghost", 1, 1),
                on(FaultType.NETWORK_PARTITION, null, null), at(FaultType.PROCESSING_FAILURE, "b", 2))) {
            assertThatThrownBy(() -> run(m, 10, 1, f)).isInstanceOf(DomainException.class);
        }
    }
}
