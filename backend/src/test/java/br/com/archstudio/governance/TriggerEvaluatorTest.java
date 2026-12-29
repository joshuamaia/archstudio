package br.com.archstudio.governance;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.DecisionGovernance;
import br.com.archstudio.decision.domain.model.DecisionLink;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.decision.domain.model.DecisionRecord.Content;
import br.com.archstudio.decision.domain.model.DecisionRecord.Edition;
import br.com.archstudio.decision.domain.model.DecisionStatus;
import br.com.archstudio.decision.domain.model.ReviewState;
import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Operator;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Type;
import br.com.archstudio.governance.domain.model.Hit;
import br.com.archstudio.governance.domain.model.ReviewAlert;
import br.com.archstudio.governance.domain.model.ReviewAlert.Classification;
import br.com.archstudio.governance.domain.model.ReviewAlert.Resolution;
import br.com.archstudio.governance.domain.model.ReviewAlert.Source;
import br.com.archstudio.governance.domain.service.ArchitectureState;
import br.com.archstudio.governance.domain.service.ConflictDetector;
import br.com.archstudio.governance.domain.service.GovernanceScorer;
import br.com.archstudio.governance.domain.service.LinkResolver;
import br.com.archstudio.governance.domain.service.TriggerEvaluator;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.support.Models;
import br.com.archstudio.versioning.domain.service.ModelComparator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TriggerEvaluatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    private static Models base(Object... app) {
        return model().add("web", "WEB_APPLICATION").add("app", "MODULAR_MONOLITH", app).add("db", "POSTGRESQL", "technology", "PostgreSQL")
                .link("web", "app", Protocol.REST).link("app", "db", Protocol.JDBC);
    }

    private static ReviewTrigger trigger(Type type, String target, String subject, Operator operator, String value, boolean strict) {
        return new ReviewTrigger(null, type, target == null ? null : id(target), subject, null, operator, value, Severity.HIGH, strict, "");
    }

    private static ReviewTrigger on(Type type) {
        return trigger(type, null, null, null, null, false);
    }

    private static DecisionRecord decision(List<UUID> components, List<DecisionLink> links, ReviewTrigger... triggers) {
        Content content = new Content("c", "p", "", null, "d", "j", null, null, null);
        DecisionRecord proposed = DecisionRecord.propose(UUID.randomUUID(), 1, new Edition("Modular monolith", DecisionStatus.PROPOSED, content,
                components, null, null, new DecisionGovernance(null, null, null, links, List.of(triggers), null, null)), false, Instant.EPOCH);
        return proposed.with(DecisionStatus.ACCEPTED, proposed.governance().accepted(TODAY, "r1"), null, List.of(), Instant.EPOCH);
    }

    private static List<Hit> evaluate(DecisionRecord d, ArchitectureModel before, ArchitectureModel after) {
        return TriggerEvaluator.evaluate(d, before == null ? null : ArchitectureState.of(before, 1), ArchitectureState.of(after, null), "r1", TODAY);
    }

    private static List<Hit> evaluate(ReviewTrigger trigger, ArchitectureModel after) {
        return evaluate(decision(List.of(id("app")), null, trigger), base().build(), after);
    }

    @Test
    void singleInstanceAssumptionIsFlaggedWithEvidence() {
        var d = decision(List.of(id("app")), null, trigger(Type.INSTANCES, null, null, Operator.GT, "1", false));
        assertThat(evaluate(d, null, base("replicas", 1).build())).isEmpty();
        assertThat(evaluate(d, null, base("replicas", 3).build())).singleElement().satisfies(h -> {
            assertThat(h.evidence().expected()).isEqualTo("> 1");
            assertThat(h.evidence().observed()).isEqualTo("3");
            assertThat(h.evidence().names()).containsEntry(id("app"), "app");
            assertThat(h.classification()).as("nobody said that it contradicts the decision").isEqualTo(Classification.NEEDS_EVALUATION);
        });
        assertThat(d.status()).as("a trigger never changes the decision").isEqualTo(DecisionStatus.ACCEPTED);
    }

    @Test
    void strictTriggersAreIncompatibilities() {
        assertThat(evaluate(trigger(Type.INSTANCES, "app", null, Operator.GT, "1", true), base("replicas", 2).build()))
                .singleElement().satisfies(h -> assertThat(h.classification()).isEqualTo(Classification.INCOMPATIBLE));
    }

    @Test
    void structuralChangesAreMeasuredAgainstTheReference() {
        var service = base().add("billing", "MICROSERVICE").link("app", "billing", Protocol.REST).build();
        assertThat(evaluate(on(Type.SERVICE_ADDED), service)).singleElement().satisfies(h -> assertThat(h.evidence().observed()).isEqualTo("billing"));
        assertThat(evaluate(on(Type.DEPENDENCY_ADDED), service)).singleElement()
                .satisfies(h -> assertThat(h.evidence().observed()).isEqualTo("app → billing (REST)"));
        assertThat(evaluate(on(Type.NEW_SINGLE_POINT_OF_FAILURE), service)).extracting(h -> h.evidence().observed()).containsExactly("billing");
        assertThat(evaluate(on(Type.SCALING_STRATEGY_CHANGED), base("autoscaling", true, "maxReplicas", 5).build())).singleElement()
                .satisfies(h -> assertThat(h.evidence().observed()).contains("autoscaling=true", "maxReplicas=5"));
        assertThat(evaluate(on(Type.TECHNOLOGY_CHANGED), base("technology", "Quarkus").build())).hasSize(1);
        assertThat(evaluate(on(Type.PROVIDER_CHANGED), base("provider", "Other cloud").build())).hasSize(1);
        for (Type type : List.of(Type.SERVICE_ADDED, Type.DEPENDENCY_ADDED, Type.SCALING_STRATEGY_CHANGED, Type.DATABASE_CHANGED,
                Type.TECHNOLOGY_CHANGED, Type.COMPONENT_REMOVED, Type.PROTOCOL_CHANGED, Type.REQUIREMENTS_CHANGED)) {
            assertThat(evaluate(on(type), base().build())).as(type.name()).isEmpty();
            assertThat(evaluate(decision(List.of(id("app")), null, on(type)), null, service)).as("without a reference nothing can be compared").isEmpty();
        }
    }

    @Test
    void databaseAndProtocolChanges() {
        var mongo = model().add("web", "WEB_APPLICATION").add("app", "MODULAR_MONOLITH").add("mongo", "MONGODB", "technology", "MongoDB")
                .link("web", "app", Protocol.REST).link("app", "mongo", Protocol.TCP).build();
        assertThat(evaluate(on(Type.DATABASE_CHANGED), mongo)).singleElement().satisfies(h -> {
            assertThat(h.evidence().expected()).isEqualTo("PostgreSQL");
            assertThat(h.evidence().observed()).isEqualTo("MongoDB");
        });
        var m = base().build();
        var changed = new ArchitectureModel(m.components(), m.connections().stream().map(e -> !e.targetId().equals(id("app")) ? e
                : new br.com.archstudio.shared.domain.model.ConnectionEdge(e.id(), e.sourceId(), e.targetId(), Protocol.GRPC, true, "", null)).toList(), List.of());
        assertThat(evaluate(on(Type.PROTOCOL_CHANGED), changed)).singleElement().satisfies(h -> assertThat(h.evidence().observed()).isEqualTo("protocol=GRPC"));
        assertThat(evaluate(on(Type.COMMUNICATION_STYLE_CHANGED), changed)).singleElement().satisfies(h -> {
            assertThat(h.evidence().expected()).isEqualTo("async=false");
            assertThat(h.evidence().connectionIds()).hasSize(1);
        });
    }

    @Test
    void removedComponentsAreReportedOnceEvenWithoutATrigger() {
        var without = model().add("web", "WEB_APPLICATION").build();
        assertThat(evaluate(decision(List.of(id("app")), null), base().build(), without)).singleElement().satisfies(h -> {
            assertThat(h.triggerId()).isNull();
            assertThat(h.type()).isEqualTo(Type.COMPONENT_REMOVED);
            assertThat(h.evidence().expected()).isEqualTo("app");
        });
        assertThat(evaluate(on(Type.COMPONENT_REMOVED), without)).hasSize(1);
        assertThat(evaluate(trigger(Type.COMPONENT_REMOVED, "app", null, null, null, true), without)).hasSize(1);
        var technology = decision(null, List.of(new DecisionLink(DecisionLink.Type.TECHNOLOGY, null, "postgresql")));
        assertThat(evaluate(technology, base().build(), without)).singleElement()
                .satisfies(h -> assertThat(h.type()).isEqualTo(Type.TECHNOLOGY_CHANGED));
    }

    @Test
    void metricsDatesAndRequirements() {
        var m = base("cpuCores", 4).build();
        assertThat(evaluate(trigger(Type.PROPERTY, "app", "cpuCores", Operator.GTE, "4", false), m)).hasSize(1);
        assertThat(evaluate(trigger(Type.PROPERTY, "app", "memoryMb", Operator.GTE, "0", false), m)).as("not informed proves nothing").isEmpty();
        assertThat(evaluate(trigger(Type.PROPERTY, "db", "technology", Operator.NEQ, "postgresql", false), m)).isEmpty();
        assertThat(evaluate(trigger(Type.COUPLING, "app", null, Operator.GTE, "2", false), m)).hasSize(1);
        assertThat(evaluate(trigger(Type.INDICATOR, null, "redundancy", Operator.LT, "50", false), m)).hasSize(1);
        assertThat(evaluate(trigger(Type.ASSUMPTION_EXPIRED, null, null, null, "2026-06-01", false), m)).hasSize(1);
        assertThat(evaluate(trigger(Type.REVIEW_DATE, null, null, null, "2026-06-02", false), m)).isEmpty();
        assertThat(TriggerEvaluator.evaluate(decision(null, null, on(Type.REQUIREMENTS_CHANGED)), null, ArchitectureState.of(m, null), "r2", TODAY)).hasSize(1);
    }

    @Test
    void namesReachComponentsAndConnections() {
        var m = model().add("a", "MICROSERVICE", "boundedContext", "Sales", "environment", "prod", "businessFlow", "Buy, Track")
                .add("b", "MICROSERVICE", "technology", "Spring Boot", "replicas", 2).link("a", "b", Protocol.REST, "circuitBreaker", true).build();
        for (Object[] c : new Object[][]{{DecisionLink.Type.BOUNDED_CONTEXT, "sales", "a"}, {DecisionLink.Type.ENVIRONMENT, "PROD", "a"},
                {DecisionLink.Type.BUSINESS_FLOW, "track", "a"}, {DecisionLink.Type.TECHNOLOGY, "spring boot", "b"},
                {DecisionLink.Type.PATTERN, "replication", "b"}}) {
            var d = decision(null, List.of(new DecisionLink((DecisionLink.Type) c[0], null, (String) c[1])));
            assertThat(LinkResolver.components(d, m)).as(c[1].toString()).containsExactly(id((String) c[2]));
        }
        var breaker = decision(null, List.of(new DecisionLink(DecisionLink.Type.PATTERN, null, "Circuit breaker")));
        assertThat(LinkResolver.connections(breaker, m)).containsExactly(id("a>bREST"));
        assertThat(LinkResolver.components(breaker, m)).containsExactlyInAnyOrder(id("a"), id("b"));
        var edge = decision(null, List.of(new DecisionLink(DecisionLink.Type.CONNECTION, id("a>bREST"), null)));
        assertThat(LinkResolver.components(edge, m)).hasSize(2);
        assertThatThrownBy(() -> new DecisionLink(DecisionLink.Type.CONNECTION, null, "x")).isInstanceOf(DomainException.class);
    }

    @ParameterizedTest
    @CsvSource({"INSTANCES,,,", "INSTANCES,,GT,many", "PROPERTY,,EQ,1", "INDICATOR,luck,GT,1", "REVIEW_DATE,,,tomorrow",
            "SIMULATION,,,DEGRADED", "PROPERTY,technology,GT,Java"})
    void incompleteTriggersAreRefused(Type type, String subject, Operator operator, String value) {
        assertThatThrownBy(() -> trigger(type, null, subject, operator, value, false)).isInstanceOf(DomainException.class);
    }

    @ParameterizedTest
    @CsvSource({"GT,2,3,true", "GT,2,2,false", "GTE,2,2,true", "LT,2,1,true", "LTE,2,2,true", "EQ,2,2.0,true", "NEQ,2,2,false", "EQ,Java,java,true", "NEQ,Java,Go,true"})
    void operators(Operator operator, String reference, String observed, boolean expected) {
        assertThat(trigger(Type.PROPERTY, null, "x", operator, reference, false).matches(observed)).isEqualTo(expected);
    }

    @Test
    void contradictoryDecisionsAreDetected() {
        var single = decision(List.of(id("app")), null, trigger(Type.INSTANCES, null, null, Operator.GT, "1", true));
        var redundant = decision(List.of(id("app")), null, trigger(Type.INSTANCES, "app", null, Operator.LT, "2", true));
        var compatible = decision(List.of(id("app")), null, trigger(Type.INSTANCES, null, null, Operator.GT, "4", true));
        var hint = decision(List.of(id("app")), null, trigger(Type.INSTANCES, null, null, Operator.LT, "2", false));
        var m = base().build();
        assertThat(ConflictDetector.detect(List.of(single, redundant), m)).singleElement().satisfies(c -> {
            assertThat(c.componentId()).isEqualTo(id("app"));
            assertThat(c.firstRule()).isEqualTo("> 1");
            assertThat(c.secondRule()).isEqualTo("< 2");
        });
        assertThat(ConflictDetector.detect(List.of(single, compatible), m)).isEmpty();
        assertThat(ConflictDetector.detect(List.of(single, hint), m)).as("only strict rules can contradict each other").isEmpty();
    }

    @Test
    void driftAndGovernanceScores() {
        var before = base().build();
        var after = base("replicas", 3).add("billing", "MICROSERVICE").link("app", "billing", Protocol.REST).build();
        var d = decision(List.of(id("app")), null, trigger(Type.INSTANCES, null, null, Operator.GT, "1", true));
        var alert = ReviewAlert.raise(d.projectId(), d.id(), evaluate(d, before, after).getFirst(), Source.SAVE, Instant.EPOCH);
        double none = GovernanceScorer.drift(ModelComparator.compare(before, before), List.of(d), List.of());
        double structural = GovernanceScorer.drift(ModelComparator.compare(before, after), List.of(d), List.of());
        double both = GovernanceScorer.drift(ModelComparator.compare(before, after), List.of(d), List.of(alert));
        assertThat(none).isZero();
        assertThat(structural).isBetween(1d, 50d);
        assertThat(both).isEqualTo(structural + 50);

        var state = ArchitectureState.of(after, null);
        var healthy = GovernanceScorer.metrics(List.of(d), state, List.of(), 0);
        var flagged = GovernanceScorer.metrics(List.of(new DecisionRecord(d.id(), d.projectId(), 1, d.title(), d.status(), d.content(), d.componentIds(),
                List.of(), null, false, d.createdAt(), d.updatedAt(), 0, d.governance(), ReviewState.POTENTIAL_CONFLICT)), state, List.of(alert), both);
        assertThat(flagged.governanceScore()).isLessThan(healthy.governanceScore());
        assertThat(flagged.pendingReview()).isEqualTo(1);
        assertThat(flagged.potentialConflicts()).isEqualTo(1);
        assertThat(flagged.alertsBySeverity()).containsEntry(Severity.HIGH, 1L);
        assertThat(healthy.criticalWithoutDecision()).contains(id("db"), id("billing")).doesNotContain(id("app"));
        assertThat(GovernanceScorer.metrics(List.of(), ArchitectureState.of(ArchitectureModel.empty(), null), List.of(), 0).governanceScore()).isNull();
    }

    @Test
    void alertsCloseWithAReasonAndAreNotRepeated() {
        var d = decision(List.of(id("app")), null, trigger(Type.INSTANCES, null, null, Operator.GT, "1", false));
        Hit three = evaluate(d, null, base("replicas", 3).build()).getFirst();
        Hit four = evaluate(d, null, base("replicas", 4).build()).getFirst();
        var alert = ReviewAlert.raise(d.projectId(), d.id(), three, Source.SAVE, Instant.EPOCH);
        assertThatThrownBy(() -> alert.closed(Resolution.RISK_ACCEPTED, "", Instant.EPOCH)).isInstanceOf(DomainException.class);
        var closed = alert.closed(Resolution.RISK_ACCEPTED, "sessions are external", Instant.EPOCH);
        assertThat(closed.answers(three)).isTrue();
        assertThat(closed.answers(four)).as("the situation changed again").isFalse();
        assertThat(alert.cleared(Instant.EPOCH).answers(three)).isFalse();
        assertThat(alert.closed(Resolution.FALSE_POSITIVE, "", Instant.EPOCH).status()).isEqualTo(ReviewAlert.Status.DISMISSED);
        assertThatThrownBy(() -> closed.acknowledged(Instant.EPOCH)).isInstanceOf(DomainException.class);
    }
}
