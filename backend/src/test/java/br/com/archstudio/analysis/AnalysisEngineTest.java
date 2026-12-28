package br.com.archstudio.analysis;

import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.analysis.domain.rule.ArchitectureRule;
import br.com.archstudio.analysis.domain.rule.RuleRegistry;
import br.com.archstudio.analysis.domain.service.AnalysisEngine;
import br.com.archstudio.shared.application.port.Localization.Language;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.shared.infrastructure.text.YamlLocalization;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static br.com.archstudio.shared.domain.model.Protocol.*;
import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class AnalysisEngineTest {

    private static final AnalysisEngine ENGINE = new AnalysisEngine(RuleRegistry.builtIn());

    private static AnalysisReport analyse(ArchitectureModel model) {
        return ENGINE.analyse(model, Map.of(), (r, c, t) -> { });
    }

    private static List<Finding> findings(ArchitectureModel model, String rule) {
        return analyse(model).findings().stream().filter(f -> f.ruleId().equals(rule)
                && f.status() != FindingStatus.INSUFFICIENT_INFORMATION).toList();
    }

    private static RuleOutcome.State state(ArchitectureModel model, String rule) {
        return analyse(model).outcomes().stream().filter(o -> o.ruleId().equals(rule)).findFirst().orElseThrow().state();
    }

    private static Models api(Object... properties) {
        return model().add("web", "WEB_APPLICATION").add("api", "MICROSERVICE", properties).link("web", "api", REST);
    }

    /** rule, model that violates it, model that satisfies it. */
    static Stream<Arguments> examples() {
        Models fanOut = model().add("hub", "MICROSERVICE");
        IntStream.range(0, 8).forEach(i -> fanOut.add("s" + i, "MICROSERVICE").link("hub", "s" + i, REST));
        Models central = model().add("core", "MICROSERVICE");
        IntStream.range(0, 5).forEach(i -> central.add("s" + i, "MICROSERVICE").link("s" + i, "core", REST));
        Models chain = model().add("n0", "MICROSERVICE");
        IntStream.range(1, 7).forEach(i -> chain.add("n" + i, "MICROSERVICE")
                .link("n" + (i - 1), "n" + i, REST, "retryAttempts", 3));
        Models readers = model().add("db", "POSTGRESQL");
        IntStream.range(0, 3).forEach(i -> readers.add("m" + i, "MONOLITH").link("m" + i, "db", JDBC));
        Models identity = model();
        IntStream.range(0, 3).forEach(i -> identity.add("m" + i, "MICROSERVICE"));
        Models pair = model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").link("a", "b", REST);
        return Stream.of(
                arguments("AR001", model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").link("a", "b", REST).link("b", "a", REST), pair),
                arguments("AR002", model().add("a", "MICROSERVICE").add("b", "MICROSERVICE"), pair),
                arguments("AR003", api().add("x", "MICROSERVICE").add("y", "MICROSERVICE").link("x", "y", REST), api()),
                arguments("AR004", fanOut, pair),
                arguments("AR005", central, fanOut),
                arguments("AR006", chain, pair),
                arguments("AR007", api().add("x", "MICROSERVICE").add("y", "MICROSERVICE").link("x", "y", REST), api()),
                arguments("AR008", model().add("web", "WEB_APPLICATION").add("db", "POSTGRESQL").link("web", "db", JDBC), api()),
                arguments("AR009", api("replicas", 5, "maxReplicas", 2), api("replicas", 2, "maxReplicas", 5)),
                arguments("AR010", api("replicas", 1).add("db", "POSTGRESQL").link("api", "db", JDBC),
                        api("replicas", 2).add("db", "POSTGRESQL").link("api", "db", JDBC)),
                arguments("AR011", api("replicas", 1, "criticality", "HIGH"), api("replicas", 2, "criticality", "HIGH")),
                arguments("AR012", call("timeoutMs", 0), call("timeoutMs", 500)),
                arguments("AR013", call("retryAttempts", 0), call("retryAttempts", 2)),
                arguments("AR014", chain, pair),
                arguments("AR015", call("circuitBreaker", false), call("circuitBreaker", true)),
                arguments("AR016", external(), external("fallback", true)),
                arguments("AR017", external(), external("timeoutMs", 1000)),
                arguments("AR018", chain, pair),
                arguments("AR019", api("criticality", "HIGH", "recoveryStrategy", "NONE"), api("criticality", "HIGH", "recoveryStrategy", "RESTART")),
                arguments("AR020", api("healthCheck", false), api("healthCheck", true)),
                arguments("AR021", model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").add("db", "MYSQL")
                        .link("a", "db", JDBC).link("b", "db", JDBC), model().add("a", "MICROSERVICE").add("db", "MYSQL").link("a", "db", JDBC)),
                arguments("AR022", model().add("db", "MYSQL", "backup", false), model().add("db", "MYSQL", "backup", true)),
                arguments("AR023", model().add("db", "MYSQL", "encryptionAtRest", false), model().add("db", "MYSQL", "encryptionAtRest", true)),
                arguments("AR024", readers, model().add("db", "POSTGRESQL").add("a", "MONOLITH").link("a", "db", JDBC)),
                arguments("AR025", queue(), queue().add("dlq", "DEAD_LETTER_QUEUE").link("q", "dlq", MESSAGING)),
                arguments("AR026", model().add("a", "MICROSERVICE").add("q", "RABBITMQ").link("a", "q", MESSAGING), queue()),
                arguments("AR027", queue("throughputRps", 100), queue("throughputRps", 10)),
                arguments("AR028", model().add("q", "RABBITMQ").add("w", "WORKER", "idempotent", false).link("q", "w", MESSAGING),
                        model().add("q", "RABBITMQ").add("w", "WORKER", "idempotent", true).link("q", "w", MESSAGING)),
                arguments("AR029", api("authentication", "NONE"), api("authentication", "OAUTH2")),
                arguments("AR030", call("encrypted", false), call("encrypted", true)),
                arguments("AR031", api(), model().add("web", "WEB_APPLICATION").add("gw", "API_GATEWAY").add("api", "MICROSERVICE")
                        .add("web2", "WEB_APPLICATION").add("fw", "MICROSERVICE").link("web", "gw", REST).link("gw", "api", REST)),
                arguments("AR032", api("rateLimiting", false), api("rateLimiting", true)),
                arguments("AR033", identity, model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").add("c", "MICROSERVICE").add("k", "KEYCLOAK")),
                arguments("AR034", api(), api().add("p", "PROMETHEUS")),
                arguments("AR035", api("metrics", false), api("metrics", true)),
                arguments("AR036", api("criticality", "CRITICAL"), api("criticality", "CRITICAL", "metrics", true)),
                arguments("AR037", model().add("a", "MICROSERVICE", "capacityRps", 1000).add("b", "MICROSERVICE", "capacityRps", 100).link("a", "b", REST),
                        model().add("a", "MICROSERVICE", "capacityRps", 100).add("b", "MICROSERVICE", "capacityRps", 100).link("a", "b", REST)),
                arguments("AR038", api("throughputRps", 200, "capacityRps", 100), api("throughputRps", 50, "capacityRps", 100)),
                arguments("AR039", api("criticality", "HIGH", "replicas", 1), api("criticality", "HIGH", "replicas", 1, "autoscaling", true)),
                arguments("AR040", api("latencyMs", 5000), api("latencyMs", 50)));
    }

    private static Models call(Object... edge) {
        return model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").link("a", "b", REST, edge);
    }

    private static Models external(Object... edge) {
        return model().add("a", "MICROSERVICE").add("ext", "EXTERNAL_API").link("a", "ext", REST, edge);
    }

    private static Models queue(Object... broker) {
        return model().add("q", "RABBITMQ", broker).add("w", "WORKER", "consumerRate", 40).link("q", "w", MESSAGING);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void ruleDetectsTheProblemAndAcceptsTheCorrectedModel(String rule, Models violating, Models correct) {
        assertThat(findings(violating.build(), rule)).as("violation").isNotEmpty();
        assertThat(findings(correct.build(), rule)).as("corrected").isEmpty();
    }

    @Test
    void everyRuleHasAnExample() {
        assertThat(examples().map(a -> a.get()[0])).containsExactlyInAnyOrderElementsOf(
                ENGINE.rules().stream().map(ArchitectureRule::id).toList());
        assertThat(ENGINE.rules()).hasSizeGreaterThanOrEqualTo(30);
    }

    @Test
    void everyRuleIsDocumentedInBothLanguages() {
        YamlLocalization texts = new YamlLocalization();
        for (Language language : Language.values()) {
            Map<String, String> all = texts.all(language);
            for (ArchitectureRule rule : ENGINE.rules()) {
                String prefix = "rule." + rule.id() + ".";
                assertThat(all.entrySet().stream().filter(e -> e.getKey().startsWith(prefix)).map(e -> e.getKey().substring(prefix.length())))
                        .as(language + " " + rule.id()).containsExactlyInAnyOrder("name", "description", "criteria", "message",
                                "impact", "recommendation", "reference");
                assertThat(all).allSatisfy((k, v) -> assertThat(v).as(k).isNotEqualTo("null").isNotBlank());
            }
        }
    }

    @Test
    void messagesHaveNoUnresolvedPlaceholders() {
        YamlLocalization texts = new YamlLocalization();
        examples().flatMap(a -> analyse(((Models) a.get()[1]).build()).findings().stream()).forEach(f -> {
            String key = f.status() == FindingStatus.INSUFFICIENT_INFORMATION ? "unknown" : "rule." + f.ruleId() + ".message";
            assertThat(texts.text(key, f.evidence())).as(f.ruleId()).doesNotContain("{").doesNotContain("}");
        });
    }

    @Test
    void missingInformationIsReportedWithoutBecomingAProblem() {
        AnalysisReport report = analyse(call().build());
        assertThat(report.findings()).filteredOn(f -> f.ruleId().equals("AR012")).singleElement().satisfies(f -> {
            assertThat(f.status()).isEqualTo(FindingStatus.INSUFFICIENT_INFORMATION);
            assertThat(f.severity()).isEqualTo(Severity.INFO);
        });
        assertThat(report.outcomes()).filteredOn(o -> o.ruleId().equals("AR012")).singleElement()
                .satisfies(o -> assertThat(o.unknown()).isEqualTo(1));
    }

    @Test
    void rulesThatDoNotApplyAreNotViolations() {
        assertThat(state(api().build(), "AR025")).isEqualTo(RuleOutcome.State.NOT_APPLICABLE);
        assertThat(state(api("healthCheck", true).build(), "AR020")).isEqualTo(RuleOutcome.State.PASSED);
    }

    @Test
    void cycleClosedByMessagingIsOnlyALowRisk() {
        var found = findings(model().add("a", "MICROSERVICE").add("k", "APACHE_KAFKA").link("a", "k", EVENT).link("k", "a", EVENT)
                .build(), "AR001");
        assertThat(found).singleElement().satisfies(f -> {
            assertThat(f.status()).isEqualTo(FindingStatus.POTENTIAL_RISK);
            assertThat(f.severity()).isEqualTo(Severity.LOW);
        });
    }

    @Test
    void singlePointOfFailureListsWhatIsLost() {
        var spof = findings(api("replicas", 1).add("db", "POSTGRESQL", "replicas", 2).link("api", "db", JDBC).build(), "AR010");
        assertThat(spof).singleElement().satisfies(f -> {
            assertThat(f.componentIds()).containsExactly(id("api"), id("db"));
            assertThat(f.severity()).isEqualTo(Severity.CRITICAL);
        });
    }

    @Test
    void configurationDisablesOverridesAndTunesRules() {
        ArchitectureModel model = call("circuitBreaker", false).build();
        var disabled = ENGINE.analyse(model, Map.of("AR015", new RuleConfiguration("AR015", false, null, Map.of(), 0)), (r, c, t) -> { });
        assertThat(disabled.findings()).noneMatch(f -> f.ruleId().equals("AR015"));
        assertThat(disabled.outcomes()).anyMatch(o -> o.ruleId().equals("AR015") && o.state() == RuleOutcome.State.DISABLED);

        var overridden = ENGINE.analyse(model, Map.of("AR015", new RuleConfiguration("AR015", true, Severity.LOW, Map.of(), 0)), (r, c, t) -> { });
        assertThat(overridden.findings()).filteredOn(f -> f.ruleId().equals("AR015")).extracting(Finding::severity).containsOnly(Severity.LOW);

        var tuned = ENGINE.analyse(model, Map.of("AR006", new RuleConfiguration("AR006", true, null, Map.of("maxHops", 0d), 0)), (r, c, t) -> { });
        assertThat(tuned.findings()).anyMatch(f -> f.ruleId().equals("AR006"));
    }

    @Test
    void sameModelAlwaysProducesTheSameReport() {
        ArchitectureModel model = Models.template("distributed-monolith");
        assertThat(analyse(model)).isEqualTo(analyse(model));
    }

    @Test
    void flawedTemplatesTriggerTheProblemsTheyDescribe() {
        assertThat(analyse(Models.template("distributed-monolith")).findings()).extracting(Finding::ruleId)
                .contains("AR001", "AR002", "AR012", "AR015", "AR021", "AR022", "AR030", "AR034");
        assertThat(analyse(Models.template("fragile-chain")).findings()).extracting(Finding::ruleId)
                .contains("AR006", "AR010", "AR014", "AR018", "AR029");
        assertThat(analyse(Models.template("unprotected-queue")).findings()).extracting(Finding::ruleId)
                .contains("AR025", "AR028", "AR031");
    }

    @Test
    void goodTemplatesHaveNoCriticalFindings() {
        assertThat(Models.LIBRARY.templates().stream().filter(t -> !t.antipattern())).allSatisfy(t ->
                assertThat(analyse(t.model()).findings()).as(t.id()).noneMatch(f -> f.severity() == Severity.CRITICAL));
    }

    @Test
    void emptyModelIsHandled() {
        AnalysisReport report = analyse(ArchitectureModel.empty());
        assertThat(report.findings()).isEmpty();
        assertThat(report.outcomes()).allMatch(o -> o.state() == RuleOutcome.State.NOT_APPLICABLE);
    }

    @Test
    void metricsDescribeTheGraph() {
        var metrics = analyse(api("latencyMs", 20).add("db", "POSTGRESQL", "latencyMs", 5).link("api", "db", Protocol.JDBC).build()).metrics();
        assertThat(metrics.acyclic()).isTrue();
        assertThat(metrics.longestSyncChain()).isEqualTo(2);
        assertThat(metrics.criticalPath()).containsExactly(id("web"), id("api"), id("db"));
        assertThat(metrics.criticalPathLatencyMs()).isEqualTo(25);
        assertThat(metrics.criticalPathLatencyComplete()).isTrue();
    }
}
