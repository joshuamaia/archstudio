package br.com.archstudio.resilience;

import br.com.archstudio.resilience.domain.model.DependencyReport;
import br.com.archstudio.resilience.domain.model.DependencyReport.ComponentDependencies;
import br.com.archstudio.resilience.domain.model.DependencyReport.Concern;
import br.com.archstudio.resilience.domain.model.DependencyReport.Recovery;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;
import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.model.ResiliencePolicy;
import br.com.archstudio.resilience.domain.service.DependencyAnalyzer;
import br.com.archstudio.resilience.domain.service.PolicyApplier;
import br.com.archstudio.resilience.domain.service.ResilienceScorer;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DependencyAnalyzerTest {

    private static Models shop() {
        return model().add("web", "WEB_APPLICATION").add("gateway", "API_GATEWAY", "replicas", 2, "healthCheck", true, "recoveryStrategy", "FAILOVER")
                .add("orders", "MICROSERVICE", "criticality", "CRITICAL").add("payment", "MICROSERVICE")
                .add("db", "POSTGRESQL").add("bus", "APACHE_KAFKA").add("mail", "MESSAGE_CONSUMER")
                .link("web", "gateway", Protocol.HTTP).link("gateway", "orders", Protocol.REST)
                .link("orders", "payment", Protocol.REST, "fallback", true).link("orders", "db", Protocol.JDBC)
                .link("orders", "bus", Protocol.EVENT).link("bus", "mail", Protocol.EVENT);
    }

    private static ComponentDependencies of(DependencyReport r, String name) {
        return r.components().stream().filter(c -> c.componentId().equals(id(name))).findFirst().orElseThrow();
    }

    private static ResilienceIndicators score(ArchitectureModel m) {
        return ResilienceScorer.score(m, DependencyAnalyzer.analyse(m));
    }

    @Test
    void separatesDirectTransitiveAndHardDependencies() {
        var r = DependencyAnalyzer.analyse(shop().build());
        var orders = of(r, "orders");
        assertThat(orders.dependencies()).containsExactly(id("payment"), id("db"), id("bus"));
        assertThat(orders.transitiveDependencies()).contains(id("mail")).hasSize(4);
        assertThat(orders.transitiveDependents()).containsExactlyInAnyOrder(id("gateway"), id("web"));
        assertThat(orders.synchronousOut()).isEqualTo(2);
        assertThat(orders.asynchronousOut()).isEqualTo(1);
        assertThat(orders.instability()).isEqualTo(0.75);
        assertThat(of(r, "db").hardDependents()).containsExactlyInAnyOrder(id("orders"), id("gateway"), id("web"));
        assertThat(of(r, "payment").hardDependents()).as("the caller has a fallback").isEmpty();
        assertThat(of(r, "bus").hardDependents()).as("events do not stop the producer").isEmpty();
        assertThat(r.synchronousConnections()).isEqualTo(4);
        assertThat(r.asynchronousConnections()).isEqualTo(2);
    }

    @Test
    void findsSinglePointsOfFailureAndMissingRecovery() {
        var r = DependencyAnalyzer.analyse(shop().build());
        assertThat(r.with(Concern.SINGLE_POINT_OF_FAILURE)).containsExactlyInAnyOrder(id("orders"), id("db"));
        assertThat(of(r, "gateway").concerns()).doesNotContain(Concern.NO_REDUNDANCY, Concern.MISSING_RECOVERY);
        assertThat(of(r, "db").missing()).containsExactlyInAnyOrder(Recovery.HEALTH_CHECK, Recovery.RECOVERY_STRATEGY, Recovery.BACKUP);
        assertThat(r.critical()).contains(id("orders"), id("db")).doesNotContain(id("web"), id("mail"));
        assertThat(r.cascades().getFirst().originId()).isEqualTo(id("db"));
        assertThat(r.cascades().getFirst().share()).isEqualTo(0.5);
    }

    @Test
    void findsCyclesAndTellsTheSynchronousOnes() {
        var m = shop().link("payment", "orders", Protocol.REST).link("mail", "orders", Protocol.REST).build();
        var r = DependencyAnalyzer.analyse(m);
        assertThat(r.cycles()).singleElement().satisfies(c -> assertThat(c.componentIds()).contains(id("orders"), id("payment"), id("mail")));
        assertThat(of(r, "payment").concerns()).contains(Concern.IN_CYCLE);
        var sync = DependencyAnalyzer.analyse(model().add("a", "MICROSERVICE").add("b", "MICROSERVICE")
                .link("a", "b", Protocol.REST).link("b", "a", Protocol.REST).build());
        assertThat(sync.cycles().getFirst().synchronous()).isTrue();
    }

    @Test
    void listsTheLongestChainFirst() {
        var r = DependencyAnalyzer.analyse(shop().build());
        assertThat(r.chains().getFirst().hops()).isEqualTo(3);
        assertThat(r.chains()).allSatisfy(c -> assertThat(c.componentIds().getFirst()).isEqualTo(id("web")));
    }

    @Test
    void indicatorsImproveWithMechanismsAndStayInRange() {
        var weak = shop().build();
        var policies = weak.components().stream().filter(ResiliencePattern.REPLICATION::appliesTo)
                .flatMap(c -> java.util.stream.Stream.of(ResiliencePattern.REPLICATION, ResiliencePattern.FAILOVER, ResiliencePattern.HEALTH_CHECK)
                        .map(p -> ResiliencePolicy.enable(p, c.id()))).toList();
        var strong = PolicyApplier.apply(weak, policies);
        var before = score(weak);
        var after = score(strong);
        assertThat(after.redundancy()).isEqualTo(100).isGreaterThan(before.redundancy());
        assertThat(after.recoveryReadiness()).isGreaterThan(before.recoveryReadiness());
        assertThat(after.dependencyRisk()).isLessThan(before.dependencyRisk());
        assertThat(after.cascadingRisk()).isLessThan(before.cascadingRisk());
        assertThat(after.resilience()).isGreaterThan(before.resilience()).isLessThanOrEqualTo(100);
        assertThat(after.blastRadius()).as("replicas do not shorten the reach of a total failure").isEqualTo(before.blastRadius());
        assertThat(after.confidence()).isGreaterThan(before.confidence());
        assertThat(score(ArchitectureModel.empty()).resilience()).isBetween(0d, 100d);
    }

    @Test
    void policiesAreReadFromAndWrittenToTheModel() {
        var m = model().add("a", "MICROSERVICE", "circuitBreaker", true, "replicas", 3).add("b", "MICROSERVICE")
                .link("a", "b", Protocol.REST, "retryAttempts", 2, "backoffMs", 50).build();
        UUID edge = id("a>bREST");
        assertThat(PolicyApplier.policies(m)).extracting(ResiliencePolicy::pattern)
                .containsExactly(ResiliencePattern.CIRCUIT_BREAKER, ResiliencePattern.RETRY, ResiliencePattern.REPLICATION);
        var off = PolicyApplier.withoutMechanisms(m);
        assertThat(PolicyApplier.policies(off)).isEmpty();
        assertThat(m.component(id("a")).orElseThrow().replicas()).as("the original is untouched").isEqualTo(3);
        var on = PolicyApplier.apply(off, List.of(new ResiliencePolicy(ResiliencePattern.TIMEOUT, edge, true, Map.of("timeoutMs", 300))));
        assertThat(on.connections().getFirst().number("timeoutMs")).hasValue(300);
    }

    @Test
    void rejectsPoliciesThatDoNotFit() {
        var m = shop().build();
        UUID call = id("orders>dbJDBC");
        for (ResiliencePolicy p : List.of(new ResiliencePolicy(null, call, true, null),
                ResiliencePolicy.enable(ResiliencePattern.REPLICATION, id("web")),
                ResiliencePolicy.enable(ResiliencePattern.DEAD_LETTER_QUEUE, call),
                ResiliencePolicy.enable(ResiliencePattern.TIMEOUT, id("orders>busEVENT")),
                ResiliencePolicy.enable(ResiliencePattern.TIMEOUT, UUID.randomUUID()),
                new ResiliencePolicy(ResiliencePattern.TIMEOUT, call, true, Map.of("password", "x")),
                new ResiliencePolicy(ResiliencePattern.TIMEOUT, call, true, Map.of("timeoutMs", 0)))) {
            assertThatThrownBy(() -> PolicyApplier.apply(m, List.of(p))).isInstanceOf(DomainException.class);
        }
        assertThat(PolicyApplier.policies(PolicyApplier.apply(m, List.of(ResiliencePolicy.enable(ResiliencePattern.DEAD_LETTER_QUEUE, id("bus>mailEVENT"))))))
                .extracting(ResiliencePolicy::pattern).contains(ResiliencePattern.DEAD_LETTER_QUEUE);
    }
}
