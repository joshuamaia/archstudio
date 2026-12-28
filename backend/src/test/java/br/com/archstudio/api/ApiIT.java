package br.com.archstudio.api;

import br.com.archstudio.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static br.com.archstudio.support.Models.map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** AI disabled, demonstration data enabled: the default installation. */
class ApiIT extends IntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String url = database("api_it");
        registry.add("spring.datasource.url", () -> url);
        registry.add("archstudio.demo-data", () -> "true");
        registry.add("archstudio.ai.enabled", () -> "false");
    }

    @Autowired
    JdbcClient jdbc;

    private static Map<String, Object> component(String id, String type, String name, Object... properties) {
        return map("id", id, "type", type, "name", name, "x", 10, "y", 20, "properties", map(properties));
    }

    private static String uuid() {
        return UUID.randomUUID().toString();
    }

    private static JsonNode find(JsonNode array, String field, String value) {
        return array.valueStream().filter(n -> n.path(field).asString("").equals(value)).findFirst().orElseThrow();
    }

    @Test
    void demonstrationDataFeedsTheDashboard() {
        JsonNode d = get("/dashboard");
        assertThat(d.get("projects").asInt()).isGreaterThanOrEqualTo(3);
        assertThat(d.get("versions").asInt()).isGreaterThanOrEqualTo(4);
        assertThat(d.get("averageScore").isNumber()).isTrue();
        assertThat(d.get("favorites").valueStream().map(p -> p.get("name").asString())).contains("Aurora Store");
        assertThat(d.get("evolution").size()).isEqualTo(1);
    }

    @Test
    void projectLifecycle() {
        String id = createProject("Lifecycle", null);
        JsonNode p = get("/projects/" + id);
        ObjectNode change = json.createObjectNode().put("name", "Renamed").put("category", "Tests").put("status", "ACTIVE").put("revision", p.get("revision").asLong());
        assertThat(ok("PUT", "/projects/" + id, change).get("name").asString()).isEqualTo("Renamed");
        assertThat(call("PUT", "/projects/" + id, change).status()).as("stale revision").isEqualTo(409);

        ok("PUT", "/projects/" + id + "/favorite", Map.of("value", true));
        assertThat(get("/projects?q=renam&favorite=true").get("items").size()).isEqualTo(1);
        ok("PUT", "/projects/" + id + "/archived", Map.of("value", true));
        assertThat(get("/projects/" + id).get("status").asString()).isEqualTo("ARCHIVED");
        String copy = ok("POST", "/projects/" + id + "/duplicate", Map.of("name", "Copy")).get("id").asString();
        assertThat(copy).isNotEqualTo(id);
        assertThat(call("DELETE", "/projects/" + id, null).status()).isEqualTo(204);
        assertThat(call("GET", "/projects/" + id, null).status()).isEqualTo(404);
    }

    @Test
    void listIsPagedAndSorted() {
        JsonNode page = get("/projects?size=2&page=0&sort=name&desc=false");
        assertThat(page.get("items").size()).isEqualTo(2);
        assertThat(page.get("total").asInt()).isGreaterThan(2);
        assertThat(page.at("/items/0/name").asString()).isLessThan(page.at("/items/1/name").asString());
        assertThat(call("GET", "/projects?sort=password", null).status()).as("falls back to an allowed column").isEqualTo(200);
        assertThat(call("GET", "/projects?size=5000", null).status()).isEqualTo(400);
        assertThat(get("/projects?q=%27%20or%201%3D1%20--").get("items").size()).isZero();
    }

    @Test
    void designerPersistsReloadsAndProtectsAgainstLostUpdates() {
        String project = createProject("Designer", null);
        String a = uuid();
        String b = uuid();
        long revision = get("/projects/" + project + "/architecture").get("revision").asLong();
        Map<String, Object> model = map("revision", revision, "components",
                List.of(component(a, "MICROSERVICE", "Orders", "replicas", 2), component(b, "POSTGRESQL", "Orders DB")),
                "connections", List.of(map("id", uuid(), "sourceId", a, "targetId", b, "protocol", "JDBC", "properties", Map.of("timeoutMs", 500))),
                "groups", List.of());
        ok("PUT", "/projects/" + project + "/architecture", model);

        JsonNode loaded = get("/projects/" + project + "/architecture");
        assertThat(find(loaded.get("components"), "name", "Orders").at("/properties/replicas").asInt()).isEqualTo(2);
        assertThat(find(loaded.get("components"), "name", "Orders DB").get("category").asString()).isEqualTo("DATA");
        assertThat(loaded.at("/connections/0/properties/timeoutMs").asInt()).isEqualTo(500);

        assertThat(call("PUT", "/projects/" + project + "/architecture", model).status()).isEqualTo(409);
        model.put("revision", loaded.get("revision").asLong());
        model.put("connections", List.of(map("id", uuid(), "sourceId", b, "targetId", a, "protocol", "REST")));
        var invalid = call("PUT", "/projects/" + project + "/architecture", model);
        assertThat(invalid.status()).isIn(400, 422);
        assertThat(invalid.json().get("code").asString()).isEqualTo("data-store-cannot-call");
        assertThat(get("/projects/" + project + "/architecture").get("connections").size()).as("rolled back").isEqualTo(1);
    }

    @Test
    void componentAndConnectionResources() {
        String project = createProject("Resources", null);
        JsonNode a = ok("POST", "/projects/" + project + "/components", component(null, "MICROSERVICE", "A"));
        JsonNode b = ok("POST", "/projects/" + project + "/components", component(null, "MICROSERVICE", "B"));
        String aId = a.get("id").asString();
        JsonNode e = ok("POST", "/projects/" + project + "/connections", map("sourceId", aId, "targetId", b.get("id").asString(), "protocol", "GRPC"));
        ok("PUT", "/projects/" + project + "/components/" + aId, component(aId, "MICROSERVICE", "A2", "replicas", 3));
        ok("PUT", "/projects/" + project + "/connections/" + e.get("id").asString(), map("sourceId", aId, "targetId", b.get("id").asString(), "protocol", "REST"));
        assertThat(get("/projects/" + project + "/connections").get(0).get("protocol").asString()).isEqualTo("REST");
        call("DELETE", "/projects/" + project + "/components/" + aId, null);
        assertThat(get("/projects/" + project + "/components").size()).isEqualTo(1);
        assertThat(get("/projects/" + project + "/connections").size()).as("connections go with the component").isZero();
    }

    @Test
    void analysisStreamsProgressAndProducesTheScore() {
        String project = createProject("Analysis", "distributed-monolith");
        var events = stream("/projects/" + project + "/analysis/stream", null);
        assertThat(events).filteredOn(x -> x.name().equals("progress")).hasSizeGreaterThanOrEqualTo(30);
        JsonNode result = events.getLast().data();
        assertThat(events.getLast().name()).isEqualTo("result");
        JsonNode finding = find(result.get("findings"), "ruleId", "AR001");
        assertThat(finding.get("message").asString()).isNotBlank().doesNotContain("{");
        assertThat(finding.get("recommendation").asString()).isNotBlank();

        JsonNode portuguese = ok("GET", "/projects/" + project + "/analysis/latest", null, "Accept-Language", "pt-BR");
        assertThat(find(portuguese.get("findings"), "ruleId", "AR001").get("message").asString())
                .isNotEqualTo(finding.get("message").asString());

        JsonNode scores = get("/projects/" + project + "/scores");
        assertThat(scores.size()).isEqualTo(1);
        assertThat(scores.at("/0/overall").asDouble()).isBetween(0d, 80d);
        assertThat(scores.at("/0/dimensions").size()).isEqualTo(8);
    }

    @Test
    void rulesCanBeConfiguredAndRestored() {
        JsonNode rule = find(get("/analysis-rules"), "id", "AR006");
        assertThat(get("/analysis-rules").size()).isGreaterThanOrEqualTo(30);
        JsonNode changed = ok("PUT", "/analysis-rules/AR006", map("enabled", false, "parameters", Map.of("maxHops", 9), "revision", rule.get("revision").asLong()));
        assertThat(changed.get("enabled").asBoolean()).isFalse();
        assertThat(call("PUT", "/analysis-rules/AR006", map("enabled", true, "parameters", Map.of("nope", 9), "revision", changed.get("revision").asLong())).status()).isIn(400, 422);
        ok("PUT", "/analysis-rules/AR006", map("enabled", true, "revision", changed.get("revision").asLong()));
        assertThat(call("PUT", "/analysis-rules/AR999", map("enabled", true)).status()).isEqualTo(404);
    }

    @Test
    void versionsAreImmutableComparableAndRestorable() {
        JsonNode legacy = find(get("/projects?q=Legacy").get("items"), "name", "Legacy Orders");
        String project = ok("POST", "/projects/" + legacy.get("id").asString() + "/duplicate", Map.of("name", "Versions")).get("id").asString();
        JsonNode v1 = ok("POST", "/projects/" + project + "/versions", Map.of("name", "One"));
        JsonNode w = get("/projects/" + project + "/architecture");
        JsonNode first = w.get("components").get(0);
        ((ObjectNode) first.get("properties")).put("replicas", 7);
        ok("PUT", "/projects/" + project + "/architecture", w);
        JsonNode v2 = ok("POST", "/projects/" + project + "/versions", Map.of("name", "Two"));

        JsonNode diff = get("/projects/%s/versions/compare?from=%s&to=%s".formatted(project, v1.get("id").asString(), v2.get("id").asString()));
        assertThat(diff.at("/diff/modifiedComponents/0/changes/0/property").asString()).isEqualTo("replicas");
        assertThat(diff.at("/before/score/overall").isNumber()).isTrue();
        assertThat(diff.at("/after/monthlyCost").isNumber()).isTrue();

        JsonNode v3 = ok("POST", "/projects/" + project + "/versions/" + v1.get("id").asString() + "/restore", Map.of("description", "back"));
        assertThat(v3.get("number").asInt()).isEqualTo(3);
        assertThat(v3.get("restoredFrom").asInt()).isEqualTo(1);
        assertThat(get("/projects/%s/versions/compare?from=%s".formatted(project, v1.get("id").asString())).at("/diff/modifiedComponents").size()).isZero();
        assertThat(get("/projects/" + project + "/versions").size()).isEqualTo(3);
        String copy = ok("POST", "/projects/" + project + "/versions/" + v2.get("id").asString() + "/duplicate", Map.of("projectName", "From v2")).get("projectId").asString();
        assertThat(get("/projects/" + copy + "/architecture").get("components").size()).isEqualTo(w.get("components").size());

        assertThatThrownBy(() -> jdbc.sql("update architecture_version set name = 'hacked' where id = ?::uuid").param(v1.get("id").asString()).update())
                .hasMessageContaining("immutable");
        assertThat(call("DELETE", "/projects/" + project, null).status()).as("a project can still be removed").isEqualTo(204);
    }

    @Test
    void simulationStreamsFramesAndKeepsHistory() {
        String project = createProject("Simulation", "ecommerce");
        String target = find(get("/projects/" + project + "/components"), "name", "Orders DB").get("id").asString();
        Map<String, Object> config = map("durationSeconds", 30, "baseRps", 200, "seed", 42, "jitterPercent", 5, "retriesEnabled", true,
                "circuitBreakersEnabled", true, "fallbacksEnabled", true, "faults", List.of(map("type", "COMPONENT_DOWN", "componentId", target,
                        "atSecond", 5, "durationSeconds", 10, "magnitude", 0)));
        var events = stream("/projects/" + project + "/simulations", map("name", "Database failure", "config", config));
        assertThat(events.getFirst().name()).isEqualTo("started");
        assertThat(events).filteredOn(e -> e.name().equals("frame")).hasSize(31);
        assertThat(events.getLast().name()).isEqualTo("completed");
        String id = events.getLast().data().get("id").asString();
        assertThat(events.getLast().data().get("status").asString()).isEqualTo("COMPLETED");

        var again = stream("/projects/" + project + "/simulations", map("name", "Same seed", "config", config));
        assertThat(again.getLast().data().get("summary")).isEqualTo(events.getLast().data().get("summary"));
        assertThat(get("/projects/" + project + "/simulations").size()).isEqualTo(2);
        assertThat(get("/projects/" + project + "/simulations/" + id + "/events").size()).isPositive();
        assertThat(get("/projects/%s/simulations/compare?left=%s&right=%s".formatted(project, id, again.getLast().data().get("id").asString())).has("left")).isTrue();

        JsonNode scenario = ok("POST", "/projects/" + project + "/simulations/scenarios", map("name", "DB down", "config", config));
        assertThat(get("/projects/" + project + "/simulations/scenarios").size()).isEqualTo(1);
        assertThat(call("DELETE", "/projects/" + project + "/simulations/scenarios/" + scenario.get("id").asString(), null).status()).isEqualTo(204);
        assertThat(get("/dashboard").get("latestSimulations").size()).isPositive();
    }

    @Test
    void savingWhileDeletingNeverFailsUnexpectedly() throws Exception {
        for (int round = 0; round < 5; round++) {
            String project = createProject("Concurrent " + round, "ecommerce");
            JsonNode a = get("/projects/" + project + "/architecture");
            Map<String, Object> model = map("revision", a.get("revision").asLong(), "components", a.get("components"),
                    "connections", a.get("connections"), "groups", a.get("groups"));
            try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                var saves = java.util.stream.IntStream.range(0, 4)
                        .mapToObj(i -> executor.submit(() -> call("PUT", "/projects/" + project + "/architecture", model).status())).toList();
                var deletion = executor.submit(() -> call("DELETE", "/projects/" + project, null).status());
                assertThat(deletion.get()).isEqualTo(204);
                for (var save : saves) {
                    assertThat(save.get()).isIn(200, 404, 409);
                }
            }
        }
    }

    @Test
    void simulationErrorsArriveAsEvents() {
        String project = createProject("Empty", null);
        var events = stream("/projects/" + project + "/simulations", map("name", "x", "config", map("durationSeconds", 10, "baseRps", 1)));
        assertThat(events).anySatisfy(e -> assertThat(e.name()).isEqualTo("error"));
    }

    @Test
    void capacityAndCosts() {
        String project = createProject("Numbers", "ecommerce");
        Map<String, Object> capacity = map("requestsPerSecond", 300, "processingTimeMs", 50, "consumerRate", 50, "targetUtilization", 0.7, "horizonMonths", 12);
        JsonNode plan = ok("POST", "/projects/" + project + "/capacity-plans", map("name", "Peak", "parameters", capacity));
        var outOfRange = call("POST", "/projects/" + project + "/capacity-plans/preview", map("parameters", map("requestsPerSecond", -1)));
        assertThat(outOfRange.status()).isEqualTo(422);
        assertThat(outOfRange.json().get("detail").asString()).contains("requestsPerSecond");
        assertThat(plan.at("/result/entryRps").asDouble()).isEqualTo(300);
        assertThat(ok("POST", "/projects/" + project + "/capacity-plans/preview", map("parameters", capacity)).get("components").size()).isPositive();
        assertThat(get("/projects/" + project + "/capacity-plans").size()).isEqualTo(1);

        String c = find(get("/projects/" + project + "/components"), "name", "Orders DB").get("id").asString();
        Map<String, Object> cost = map("currency", "BRL", "sharedFixedCost", 100, "horizonMonths", 6, "items", Map.of(c, Map.of("fixedCost", 50.5)));
        JsonNode e1 = ok("POST", "/projects/" + project + "/cost-estimates", map("name", "A", "parameters", cost));
        assertThat(e1.at("/result/monthly").decimalValue()).isEqualByComparingTo("150.50");
        JsonNode e2 = ok("POST", "/projects/" + project + "/cost-estimates", map("name", "B", "parameters", map("currency", "BRL", "sharedFixedCost", 200, "horizonMonths", 1)));
        assertThat(get("/cost-estimates/compare?left=" + e1.get("id").asString() + "&right=" + e2.get("id").asString())).isNotNull();
        assertThat(call("DELETE", "/projects/" + project + "/cost-estimates/" + e1.get("id").asString(), null).status()).isEqualTo(204);
    }

    @Test
    void decisionsKeepHistoryAndExportMarkdown() {
        String project = createProject("Decisions", null);
        Map<String, Object> body = map("title", "Use Kafka <b>", "status", "PROPOSED", "context", "Context", "problem", "Problem",
                "alternatives", List.of(map("name", "RabbitMQ", "description", "Simpler")), "decision", "Kafka", "positiveConsequences", List.of("Replay"));
        JsonNode d = ok("POST", "/projects/" + project + "/decisions", body);
        assertThat(d.get("number").asInt()).isEqualTo(1);
        body.put("status", "ACCEPTED");
        body.put("revision", d.get("revision").asLong());
        JsonNode accepted = ok("PUT", "/projects/" + project + "/decisions/" + d.get("id").asString(), body);
        assertThat(accepted.get("status").asString()).isEqualTo("ACCEPTED");
        assertThat(call("PUT", "/projects/" + project + "/decisions/" + d.get("id").asString(), body).status()).isEqualTo(409);
        assertThat(get("/projects/" + project + "/decisions/" + d.get("id").asString() + "/history").size()).isEqualTo(2);
        assertThat(call("GET", "/projects/" + project + "/decisions/" + d.get("id").asString() + "/markdown", null, "Accept-Language", "pt-BR").body())
                .startsWith("# ADR-0001: Use Kafka &lt;b>").contains("## Alternativas consideradas", "- Replay");
        assertThat(get("/projects/" + project + "/decisions?q=kafka&status=ACCEPTED").size()).isEqualTo(1);
        assertThat(call("DELETE", "/projects/" + project + "/decisions/" + d.get("id").asString(), null).status()).isEqualTo(409);
    }

    @Test
    void exportAndImportRoundTrip() {
        String project = createProject("Round trip", "microservices-gateway");
        JsonNode document = get("/projects/" + project + "/export");
        String imported = ok("POST", "/projects/import", document).get("projectId").asString();
        JsonNode copy = get("/projects/" + imported + "/export");
        assertThat(copy.get("components").size()).isEqualTo(document.get("components").size());
        assertThat(copy.get("connections").size()).isEqualTo(document.get("connections").size());
        assertThat(copy.get("components").valueStream().map(c -> c.get("name").asString() + c.get("properties")).toList())
                .containsExactlyInAnyOrderElementsOf(document.get("components").valueStream().map(c -> c.get("name").asString() + c.get("properties")).toList());
        assertThat(call("GET", "/projects/" + project + "/export?format=mermaid", null).body()).contains("flowchart LR");
        assertThat(call("GET", "/projects/" + project + "/export?format=plantuml", null).body()).startsWith("@startuml");
        assertThat(call("GET", "/projects/" + project + "/export?format=svg", null).body()).startsWith("<svg");
        assertThat(call("GET", "/projects/" + project + "/export?format=markdown", null).body()).contains("```mermaid", "/ 100**");
        assertThat(call("GET", "/projects/" + project + "/export?format=exe", null).status()).isIn(400, 422);
    }

    @Test
    void importRejectsInvalidDocuments() {
        assertThat(call("POST", "/projects/import", "{not json").json().get("code").asString()).isEqualTo("invalid-json");
        var violation = call("POST", "/projects/import", "{\"schemaVersion\":\"9\",\"components\":[]}");
        assertThat(violation.json().get("code").asString()).isEqualTo("schema-violation");
        ObjectNode broken = (ObjectNode) get("/schemas/architecture-1.0");
        assertThat(call("POST", "/projects/import", broken).status()).isIn(400, 422);
    }

    @Test
    void customComponentsExtendTheCatalogue() {
        JsonNode custom = ok("POST", "/component-catalog", map("name", "Mainframe adapter", "category", "CUSTOM", "description", "x", "icon", "pi-box",
                "propertyKeys", List.of("replicas")));
        String type = custom.get("type").asString();
        String project = createProject("Custom", null);
        ok("POST", "/projects/" + project + "/components", component(null, type, "Adapter"));
        assertThat(call("DELETE", "/component-catalog/" + type, null).status()).as("in use").isEqualTo(409);
        call("DELETE", "/projects/" + project, null);
        assertThat(call("DELETE", "/component-catalog/" + type, null).status()).isEqualTo(204);
        assertThat(call("DELETE", "/component-catalog/MICROSERVICE", null).status()).isNotEqualTo(204);
        assertThat(get("/templates").size()).isGreaterThanOrEqualTo(15);
    }

    @Test
    void scoreWeightsAreConfigurable() {
        JsonNode original = get("/settings/score-weights");
        assertThat(get("/settings").isObject()).isTrue();
        assertThat(ok("PUT", "/settings/score-weights", original)).isNotNull();
    }

    @Test
    void aiIsHonestlyReportedAsDisabled() {
        assertThat(get("/ai/status").get("availability").asString()).isEqualTo("DISABLED_BY_ADMIN");
        assertThat(get("/ai/models").size()).isZero();
        assertThat(call("POST", "/ai/test", null).status()).isEqualTo(503);
        String project = createProject("No AI", "modular-monolith");
        var events = stream("/projects/" + project + "/advisor", Map.of("question", "Hello?"));
        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("error");
            assertThat(e.data().toString()).contains("ai-disabled");
        });
        assertThat(get("/actuator/health").get("status").asString()).isEqualTo("UP");
    }

    @Test
    void requestsAreGuarded() {
        var foreign = call("GET", "/projects", null, "Origin", "https://evil.example");
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(call("POST", "/projects/import", "\"" + "x".repeat(2_100_000) + "\"").status()).isEqualTo(413);
        var invalid = call("POST", "/projects", Map.of("name", ""));
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.raw().headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(invalid.raw().headers().firstValue("X-Correlation-Id")).isPresent();
        assertThat(invalid.raw().headers().firstValue("X-Content-Type-Options")).contains("nosniff");
        assertThat(call("GET", "/projects/not-a-uuid", null).status()).isEqualTo(400);
        assertThat(call("POST", "/projects", "{broken").status()).isEqualTo(400);
        assertThat(call("GET", "/nothing-here", null).status()).isEqualTo(404);
        assertThat(call("PATCH", "/projects", null).status()).isEqualTo(405);
    }

    @Test
    void metricsAndDocumentationAreAvailable() {
        String project = createProject("Metrics", "modular-monolith");
        ok("POST", "/projects/" + project + "/analysis", null);
        assertThat(get("/actuator/metrics").get("names").toString()).contains("archstudio.analysis", "jvm.memory.used", "http.server.requests");
        assertThat(get("/v3/api-docs").get("paths").size()).isGreaterThan(40);
        assertThat(call("GET", "/actuator/env", null).status()).isEqualTo(404);
    }
}
