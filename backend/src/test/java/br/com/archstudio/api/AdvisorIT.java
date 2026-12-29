package br.com.archstudio.api;

import br.com.archstudio.support.FakeOllama;
import br.com.archstudio.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Complete advisor flow against an HTTP server that follows the Ollama contract. No model is needed. */
class AdvisorIT extends IntegrationTest {

    private static final FakeOllama OLLAMA = new FakeOllama();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String url = database("advisor_it");
        registry.add("spring.datasource.url", () -> url);
        registry.add("archstudio.demo-data", () -> "false");
        registry.add("archstudio.ai.enabled", () -> "true");
        registry.add("archstudio.ai.url", OLLAMA::url);
    }

    @BeforeEach
    void reset() {
        OLLAMA.requests.clear();
        OLLAMA.tokens = List.of("Scale ", "[C1]", " and [C999].");
        OLLAMA.delayMillis = 0;
        OLLAMA.status = 200;
        OLLAMA.started = new CountDownLatch(1);
    }

    @Test
    void answersInTheContextOfTheArchitecture() {
        String project = createProject("Advisor", "ecommerce");
        var events = stream("/projects/" + project + "/advisor", Map.of("question", "Where is the risk in Orders DB?"));

        assertThat(events.getFirst().name()).isEqualTo("started");
        assertThat(events.getFirst().data().at("/references/C1").asString()).isEqualTo("Orders DB");
        assertThat(events).filteredOn(e -> e.name().equals("token")).hasSize(3);
        JsonNode done = events.getLast().data();
        assertThat(done.at("/message/content").asString()).isEqualTo("Scale **Orders DB** and [?C999].");
        assertThat(done.at("/invalidReferences/0").asString()).isEqualTo("C999");
        assertThat(OLLAMA.requests).singleElement().satisfies(r -> assertThat(r).contains("architecture_data", "RULE ENGINE FINDINGS", "SCORE"));

        String conversation = events.getFirst().data().get("conversationId").asString();
        stream("/projects/" + project + "/advisor", Map.of("question", "And then?", "conversationId", conversation));
        assertThat(OLLAMA.requests.getLast()).as("history is sent").contains("Where is the risk in Orders DB?");
        JsonNode messages = get("/projects/" + project + "/advisor/conversations/" + conversation);
        assertThat(messages.size()).isEqualTo(4);

        String answer = done.at("/message/id").asString();
        ok("PUT", "/projects/" + project + "/advisor/messages/" + answer + "/saved", Map.of("value", true));
        assertThat(get("/projects/" + project + "/advisor/saved").size()).isEqualTo(1);
        assertThat(get("/projects/" + project + "/architecture").get("revision").asLong()).as("nothing is applied").isLessThanOrEqualTo(1);
        assertThat(call("DELETE", "/projects/" + project + "/advisor/conversations/" + conversation, null).status()).isEqualTo(204);
        assertThat(get("/projects/" + project + "/advisor/conversations").size()).isZero();
    }

    @Test
    void draftIsReturnedForReviewAndNotStored() {
        String project = createProject("Draft", "ecommerce");
        OLLAMA.tokens = List.of("""
                {"title":"Use a queue","context":"[C1] is slow","problem":"p","alternatives":[{"name":"a","description":"b"}],"decision":"d",""",
                "\"justification\":\"j\",\"positiveConsequences\":[\"x\"],\"negativeConsequences\":[],\"tradeOffs\":\"t\"}");
        var events = stream("/projects/" + project + "/advisor/decision-draft", Map.of("topic", "Queue"));
        assertThat(events.getLast().data().get("title").asString()).isEqualTo("Use a queue");
        assertThat(events.getLast().data().at("/content/alternatives/0/name").asString()).isEqualTo("a");
        assertThat(get("/projects/" + project + "/decisions").size()).isZero();

        OLLAMA.tokens = List.of("I cannot do that");
        assertThat(stream("/projects/" + project + "/advisor/decision-draft", Map.of("topic", "Queue")).getLast().data().toString())
                .contains("ai-invalid-response");
    }

    @Test
    void resultsInFocusAreSentWithTheirOrigin() {
        String project = "/projects/" + ok("POST", "/demo-scenarios/integrated-governance", null).get("projectId").asString();
        String simulation = get(project + "/simulations").get(0).get("id").asString();
        String decision = get(project + "/decisions").get(0).get("id").asString();
        var events = stream(project + "/advisor", Map.of("question", "Explain", "focus",
                Map.of("simulationId", simulation, "decisionId", decision, "governance", true)));
        assertThat(events.getLast().name()).isEqualTo("completed");
        assertThat(OLLAMA.requests.getLast()).contains("RESULT IN FOCUS (simulation)", "DECISION IN FOCUS (recorded)",
                "ALERTS OF THE DECISION IN FOCUS (deterministic)", "EVIDENCE ABOUT THE DECISION IN FOCUS (simulation)",
                "failure started at: Notifications");
        assertThat(stream(project + "/advisor", Map.of("question", "Explain", "focus", Map.of("simulationId", decision)))
                .getLast().name()).isEqualTo("error");
    }

    @Test
    void suggestedTriggersAreValidatedAndNotStored() {
        String project = "/projects/" + ok("POST", "/demo-scenarios/integrated-governance", null).get("projectId").asString();
        String decision = get(project + "/decisions").get(0).get("id").asString();
        long before = get(project + "/decisions/" + decision).get("revision").asLong();
        OLLAMA.tokens = List.of("""
                {"triggers":[{"type":"INSTANCES","component":"C1","operator":"LT","value":"2","severity":"HIGH","reason":"r"},""", """
                {"type":"SIMULATION","component":"C1","failingComponent":"C2","severity":"HIGH","reason":"r"},""", """
                {"type":"INSTANCES","component":"C99","operator":"LT","value":"2","severity":"HIGH","reason":"unknown component"},""", """
                {"type":"COUPLING","severity":"LOW","reason":"no operator"}]}""");
        JsonNode draft = stream(project + "/advisor/trigger-draft/" + decision, Map.of()).getLast().data();
        assertThat(draft.get("triggers").size()).isEqualTo(2);
        assertThat(draft.get("discarded").asInt()).isEqualTo(2);
        assertThat(draft.at("/triggers/0/strict").asBoolean()).isFalse();
        assertThat(get(project + "/decisions/" + decision).get("revision").asLong()).isEqualTo(before);
    }

    @Test
    void onlyOneInferenceRunsAtATime() throws Exception {
        String project = createProject("Busy", "modular-monolith");
        OLLAMA.tokens = Collections.nCopies(20, "x");
        OLLAMA.delayMillis = 100;
        var first = CompletableFuture.supplyAsync(() -> stream("/projects/" + project + "/advisor", Map.of("question", "One")));
        assertThat(OLLAMA.started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(stream("/projects/" + project + "/advisor", Map.of("question", "Two")).getLast().data().toString()).contains("ai-busy");
        assertThat(first.get(10, TimeUnit.SECONDS).getLast().name()).isEqualTo("completed");
        assertThat(OLLAMA.requests).hasSize(1);
    }

    @Test
    void leavingBeforeTheFirstTokenFreesTheAdvisor() throws Exception {
        String project = createProject("Impatient", "modular-monolith");
        OLLAMA.delayMillis = 60_000;
        var request = HttpRequest.newBuilder(uri("/projects/" + project + "/advisor")).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"question\":\"Slow model\"}")).build();
        var answer = http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        assertThat(OLLAMA.started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(get("/ai/status").get("busy").asBoolean()).isTrue();

        answer.get(5, TimeUnit.SECONDS).body().close();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (get("/ai/status").get("busy").asBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        assertThat(get("/ai/status").get("busy").asBoolean()).isFalse();
    }

    @Test
    void settingsOnlyAcceptInstalledModels() {
        JsonNode status = get("/ai/status");
        assertThat(status.get("availability").asString()).isEqualTo("READY");
        assertThat(get("/ai/models").size()).isEqualTo(2);
        ObjectNode options = (ObjectNode) status.get("options");
        assertThat(call("PUT", "/settings/ai", options.deepCopy().put("model", "missing:1b")).json().get("code").asString()).isEqualTo("model-not-installed");
        ok("PUT", "/settings/ai", options.deepCopy().put("model", "qwen3:4b"));
        assertThat(OLLAMA.requests.getLast()).as("previous model is unloaded").contains("qwen3:8b", "\"keep_alive\":\"0\"");
        assertThat(ok("POST", "/ai/test", null).get("answer").asString()).isNotBlank();
        ok("PUT", "/settings/ai", options.deepCopy().put("enabled", false));
        assertThat(get("/ai/status").get("availability").asString()).isEqualTo("DISABLED_BY_USER");
        ok("PUT", "/settings/ai", options);
        assertThat(get("/actuator/health").at("/components/ai/details/availability").asString()).isEqualTo("READY");
    }

    @Test
    void failuresAreReportedWithoutInventingAnAnswer() {
        String project = createProject("Failure", "modular-monolith");
        OLLAMA.status = 404;
        assertThat(stream("/projects/" + project + "/advisor", Map.of("question", "Hi")).getLast().data().toString()).contains("ai-model-missing");
        OLLAMA.status = 200;
        OLLAMA.tokens = List.of(" ");
        assertThat(stream("/projects/" + project + "/advisor", Map.of("question", "Hi")).getLast().data().toString()).contains("ai-invalid-response");
    }
}
