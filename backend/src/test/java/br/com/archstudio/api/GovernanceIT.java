package br.com.archstudio.api;

import br.com.archstudio.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static br.com.archstudio.support.Models.map;
import static org.assertj.core.api.Assertions.assertThat;

/** Resilience and decision governance through HTTP, with a real database and without any AI. */
class GovernanceIT extends IntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String url = database("governance_it");
        registry.add("spring.datasource.url", () -> url);
        registry.add("archstudio.demo-data", () -> "false");
        registry.add("archstudio.ai.enabled", () -> "false");
    }

    private String demo(String id) {
        return "/projects/" + ok("POST", "/demo-scenarios/" + id, null).get("projectId").asString();
    }

    private static JsonNode find(JsonNode array, Predicate<JsonNode> test) {
        return array.valueStream().filter(test).findFirst().orElseThrow(() -> new AssertionError("not found in " + array));
    }

    private static JsonNode named(JsonNode array, String name) {
        return find(array, n -> n.path("name").asString("").equals(name));
    }

    /** Evaluations run after the commit, in another thread. */
    private JsonNode eventually(String path, Predicate<JsonNode> test) throws InterruptedException {
        JsonNode last = null;
        for (int i = 0; i < 60; i++) {
            last = get(path);
            if (test.test(last)) {
                return last;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Condition not reached: " + last);
    }

    private void change(String project, String component, Map<String, Object> properties) {
        ObjectNode model = (ObjectNode) get(project + "/architecture");
        ObjectNode target = (ObjectNode) named(model.get("components"), component).get("properties");
        properties.forEach((k, v) -> target.set(k, json.valueToTree(v)));
        ok("PUT", project + "/architecture", model);
    }

    @ParameterizedTest
    @ValueSource(strings = {"modular-monolith", "fragile-microservices", "resilient-microservices", "event-driven",
            "architecture-drift", "integrated-governance"})
    void demonstrationsAreCompleteAndEditable(String id) {
        String project = demo(id);
        assertThat(get(project + "/decisions").size()).isPositive();
        assertThat(get(project + "/decisions").valueStream()).allSatisfy(d -> assertThat(d.get("status").asString()).isEqualTo("ACCEPTED"));
        assertThat(get(project + "/versions").size()).isPositive();
        assertThat(get(project + "/simulations").size()).isEqualTo(1);
        assertThat(get(project + "/governance").at("/metrics/governanceScore").isNumber()).isTrue();
        assertThat(get(project + "/resilience").at("/indicators/resilience").isNumber()).isTrue();
    }

    @Test
    void savingADivergenceFlagsTheDecisionWithoutChangingIt() throws Exception {
        String project = demo("modular-monolith");
        assertThat(get(project + "/governance/alerts?onlyOpen=true").size()).isZero();
        change(project, "Core application", Map.of("replicas", 2));

        JsonNode alert = eventually(project + "/governance/alerts?onlyOpen=true", a -> a.size() == 1).get(0);
        assertThat(alert.get("triggerType").asString()).isEqualTo("INSTANCES");
        assertThat(alert.get("source").asString()).as("changes that arrive together are evaluated once").isIn("SAVE", "PUBLISH");
        assertThat(alert.at("/evidence/observed").asString()).isEqualTo("2");
        String decision = project + "/decisions/" + alert.get("decisionId").asString();
        assertThat(get(decision).get("status").asString()).isEqualTo("ACCEPTED");
        assertThat(get(decision).get("reviewState").asString()).isEqualTo("REVIEW_REQUIRED");

        assertThat(ok("POST", project + "/governance/alerts/" + alert.get("id").asString() + "/acknowledge", null).get("status").asString()).isEqualTo("ACKNOWLEDGED");
        assertThat(ok("POST", decision + "/review/start", Map.of("note", "looking")).get("reviewState").asString()).isEqualTo("UNDER_REVIEW");
        assertThat(call("POST", decision + "/review/complete", Map.of("resolution", "RISK_ACCEPTED")).status()).as("a justification is required").isIn(400, 422);
        JsonNode reviewed = ok("POST", decision + "/review/complete", Map.of("resolution", "RISK_ACCEPTED", "note", "Sessions moved to a cache"));
        assertThat(reviewed.get("reviewState").asString()).isEqualTo("UP_TO_DATE");
        assertThat(reviewed.at("/governance/lastReviewedOn").isNull()).isFalse();

        ok("POST", project + "/governance/evaluations", null);
        assertThat(get(project + "/governance/alerts?onlyOpen=true").size()).as("the same observation was already answered").isZero();
        change(project, "Core application", Map.of("replicas", 4));
        eventually(project + "/governance/alerts?onlyOpen=true", a -> a.size() == 1);
        change(project, "Core application", Map.of("replicas", 1));
        eventually(project + "/governance/alerts?onlyOpen=true", a -> a.isEmpty());
        assertThat(get(project + "/governance/events").size()).isGreaterThan(3);
        assertThat(get(decision + "/history").toString()).contains("Sessions moved to a cache");
    }

    @Test
    void driftIsExplainedByEvidence() {
        String project = demo("architecture-drift");
        JsonNode drift = get(project + "/governance/drift");
        assertThat(drift.get("referenceVersion").asInt()).isEqualTo(1);
        assertThat(drift.get("score").asDouble()).isPositive();
        assertThat(drift.get("decisions").size()).isEqualTo(3);
        JsonNode panel = get(project + "/governance");
        assertThat(panel.at("/metrics/potentialConflicts").asInt()).isEqualTo(2);
        assertThat(panel.get("alerts").valueStream().map(a -> a.get("classification").asString())).contains("INCOMPATIBLE", "NEEDS_EVALUATION");
        assertThat(get(project + "/decisions").valueStream().map(d -> d.get("status").asString())).containsOnly("ACCEPTED");

        JsonNode matrix = get(project + "/governance/matrix");
        assertThat(matrix.get("decisions").size()).isEqualTo(3);
        assertThat(named(matrix.get("components"), "Tax engine").get("decisionIds").size()).isZero();
        assertThat(named(matrix.get("components"), "ERP").get("decisionIds").size()).isGreaterThanOrEqualTo(2);
        assertThat(get("/dashboard").at("/governance/openAlerts").asInt()).isPositive();
        assertThat(get("/dashboard").at("/governance/attention").size()).isPositive();
    }

    @Test
    void simulationsBecomeEvidence() {
        String project = demo("integrated-governance");
        JsonNode decision = get(project + "/decisions").get(0);
        String path = project + "/decisions/" + decision.get("id").asString();
        assertThat(decision.get("reviewState").asString()).isEqualTo("POTENTIAL_CONFLICT");
        assertThat(get(path + "/evidence").get(0).get("outcome").asString()).isEqualTo("VIOLATED");
        JsonNode alert = get(project + "/governance/alerts?onlyOpen=true").get(0);
        assertThat(alert.get("source").asString()).isEqualTo("SIMULATION");
        assertThat(alert.at("/evidence/simulationId").isNull()).isFalse();
        ok("POST", project + "/governance/evaluations", null);
        assertThat(get(project + "/governance/alerts?onlyOpen=true").size()).as("only another simulation answers it").isEqualTo(1);

        JsonNode run = get(project + "/simulations").get(0);
        JsonNode impact = get(project + "/resilience/impact/" + run.get("id").asString());
        assertThat(impact.get("impactedShare").asDouble()).isPositive();
        assertThat(impact.get("recommendations").size()).isPositive();
        assertThat(call("GET", project + "/resilience/impact/" + run.get("id").asString() + "/markdown", null).body()).contains("Notifications");

        List<JsonNode> policies = impact.get("recommendations").valueStream().map(r -> r.get("policy")).toList();
        JsonNode comparison = ok("POST", project + "/resilience/comparisons", map("name", "Before and after", "config", run.get("config"),
                "left", map("withoutMechanisms", false), "right", map("withoutMechanisms", false, "policies", policies)));
        assertThat(comparison.at("/right/impact/impactedShare").asDouble()).isLessThanOrEqualTo(comparison.at("/left/impact/impactedShare").asDouble());
        String stored = project + "/resilience/comparisons/" + comparison.get("id").asString();
        assertThat(get(stored).get("name").asString()).isEqualTo("Before and after");
        assertThat(call("GET", stored + "/markdown", null).status()).isEqualTo(200);

        ok("PUT", project + "/resilience/policies", map("policies", policies, "revision", get(project + "/architecture").get("revision").asLong()));
        stream(project + "/simulations", map("name", "Again", "config", run.get("config")));
        assertThat(get(path + "/evidence").get(0).get("outcome").asString()).isEqualTo("CONFIRMED");
        assertThat(get(project + "/governance/alerts?onlyOpen=true").size()).isZero();
        assertThat(call("DELETE", stored, null).status()).isEqualTo(204);
    }

    @Test
    void policiesAreValidatedAndProtectedAgainstLostUpdates() {
        String project = demo("fragile-microservices");
        JsonNode architecture = get(project + "/architecture");
        assertThat(get("/resilience-patterns").size()).isGreaterThanOrEqualTo(15);
        assertThat(get(project + "/resilience").at("/dependencies").toString()).contains("SINGLE_POINT");
        long revision = architecture.get("revision").asLong();
        JsonNode policy = get(project + "/simulations").get(0);
        JsonNode first = get(project + "/resilience/impact/" + policy.get("id").asString()).at("/recommendations/0/policy");
        assertThat(call("PUT", project + "/resilience/policies", map("policies", List.of(first), "revision", revision + 7)).status()).isEqualTo(409);
        ObjectNode unknown = ((ObjectNode) first.deepCopy()).put("targetId", UUID.randomUUID().toString());
        assertThat(call("PUT", project + "/resilience/policies", map("policies", List.of(unknown), "revision", revision)).status()).isIn(400, 404, 422);
        ok("PUT", project + "/resilience/policies", map("policies", List.of(first), "revision", revision));
        assertThat(get(project + "/architecture").get("revision").asLong()).isGreaterThan(revision);
    }

    @Test
    void versionsAreComparedUnderTheSameFailure() {
        String project = demo("architecture-drift");
        JsonNode versions = get(project + "/versions");
        JsonNode config = get(project + "/simulations").get(0).get("config");
        JsonNode oldest = find(versions, v -> v.get("number").asInt() == 1);
        ObjectNode spike = (ObjectNode) config.deepCopy();
        spike.set("faults", json.valueToTree(List.of(map("type", "TRAFFIC_SPIKE", "atSecond", 10, "durationSeconds", 20, "magnitude", 5))));
        JsonNode c = ok("POST", project + "/resilience/comparisons", map("name", "v1 and today", "config", spike,
                "left", map("versionId", oldest.get("id").asString()), "right", map()));
        assertThat(c.at("/left/versionNumber").asInt()).isEqualTo(1);
        assertThat(c.at("/right/versionNumber").isNull()).isTrue();
        assertThat(c.at("/left/indicators/redundancy").asDouble()).isNotEqualTo(c.at("/right/indicators/redundancy").asDouble());
        assertThat(get(project + "/resilience/comparisons").size()).isEqualTo(1);
    }

    @Test
    void decisionsKeepNewFieldsAndAreReplacedWithHistory() {
        String project = demo("modular-monolith");
        String app = named(get(project + "/architecture").get("components"), "Core application").get("id").asString();
        Map<String, Object> body = map("title", "Two instances", "status", "DRAFT", "decision", "Run two instances", "justification", "Availability",
                "componentIds", List.of(app), "assumptions", List.of("Sessions are external"), "constraints", List.of("No sticky sessions"),
                "evidence", List.of("Load test of May"), "validationCriteria", List.of("One instance down, no error"), "owners", List.of("Platform team"),
                "links", List.of(map("type", "ENVIRONMENT", "value", "production")),
                "triggers", List.of(map("type", "INSTANCES", "targetId", app, "operator", "LT", "value", "2", "severity", "HIGH", "strict", true)));
        JsonNode created = ok("POST", project + "/decisions", body);
        String path = project + "/decisions/" + created.get("id").asString();
        assertThat(created.get("status").asString()).isEqualTo("DRAFT");
        assertThat(get(path).at("/content/assumptions/0").asString()).isEqualTo("Sessions are external");
        assertThat(get(path).at("/governance/triggers/0/strict").asBoolean()).isTrue();
        for (String status : List.of("PROPOSED", "ACCEPTED")) {
            body.put("status", status);
            body.put("changeReason", "to " + status);
            body.put("revision", get(path).get("revision").asLong());
            ok("PUT", path, body);
        }
        JsonNode old = find(get(project + "/decisions"), d -> d.get("title").asString().startsWith("Run a single"));
        String oldPath = project + "/decisions/" + old.get("id").asString();
        ok("POST", oldPath + "/supersede", map("replacementId", created.get("id").asString(), "reason", "Growth"));
        assertThat(get(oldPath).get("status").asString()).isEqualTo("SUPERSEDED");
        assertThat(get(oldPath).at("/governance/supersededById").asString()).isEqualTo(created.get("id").asString());
        assertThat(get(oldPath + "/history").toString()).contains("Growth");
        assertThat(call("GET", path + "/markdown", null).body()).contains("Sessions are external", "Platform team");

        body.put("triggers", List.of(map("type", "INSTANCES", "severity", "HIGH")));
        assertThat(call("POST", project + "/decisions", body).json().get("code").asString()).isEqualTo("invalid-trigger");
    }

    @Test
    void demonstrationsFollowTheLanguageAndUnknownOnesAreRefused() {
        assertThat(ok("GET", "/demo-scenarios", null, "Accept-Language", "pt-BR").toString()).contains("Monólito modular");
        assertThat(get("/demo-scenarios").size()).isEqualTo(6);
        assertThat(call("POST", "/demo-scenarios/none", null).status()).isEqualTo(404);
    }
}
