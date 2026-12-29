package br.com.archstudio.api;

import br.com.archstudio.support.IntegrationTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Optional: needs a running Ollama with the configured model. Run with {@code ./mvnw verify -Pollama -Dit.test=OllamaLiveIT}. */
@Tag("ollama")
class OllamaLiveIT extends IntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String url = database("live_it");
        registry.add("spring.datasource.url", () -> url);
        registry.add("archstudio.demo-data", () -> "false");
        registry.add("archstudio.ai.enabled", () -> "true");
    }

    @Test
    void realModelAnswersAboutTheArchitecture() {
        assertThat(get("/ai/status").get("availability").asString()).isEqualTo("READY");
        String project = createProject("Live", "fragile-chain");
        var events = stream("/projects/" + project + "/advisor", Map.of("question", "What is the main risk of this architecture?"));
        assertThat(events.getLast().name()).isEqualTo("completed");
        assertThat(events.getLast().data().at("/message/content").asString()).isNotBlank();
        assertThat(events.getLast().data().at("/message/completionTokens").asInt()).isPositive();
    }

    @Test
    void realModelProducesAStructuredDraft() {
        String project = createProject("Live draft", "fragile-chain");
        var events = stream("/projects/" + project + "/advisor/decision-draft", Map.of("topic", "Reduce the synchronous chain"));
        assertThat(events.getLast().name()).isEqualTo("completed");
        assertThat(events.getLast().data().at("/content/alternatives").size()).isPositive();
    }

    @Test
    void realModelExplainsASimulationAndSuggestsTriggers() {
        String project = ok("POST", "/demo-scenarios/integrated-governance", null).get("projectId").asString();
        String simulation = get("/projects/" + project + "/simulations").get(0).get("id").asString();
        var answer = stream("/projects/" + project + "/advisor", Map.of("question", "Explain the result of this simulation in three sentences.",
                "focus", Map.of("simulationId", simulation)));
        assertThat(answer.getLast().name()).isEqualTo("completed");
        assertThat(answer.getLast().data().at("/message/content").asString()).containsIgnoringCase("notification");

        var decision = get("/projects/" + project + "/decisions").get(0);
        var draft = stream("/projects/" + project + "/advisor/trigger-draft/" + decision.get("id").asString(), Map.of());
        assertThat(draft.getLast().name()).isEqualTo("completed");
        // Whatever the model says, only valid conditions pass and nothing is stored.
        assertThat(draft.getLast().data().get("triggers").isArray()).isTrue();
        assertThat(get("/projects/" + project + "/decisions").get(0).get("revision")).isEqualTo(decision.get("revision"));
        System.out.println("ANSWER " + answer.getLast().data().at("/message/content").asString());
        System.out.println("TRIGGERS " + draft.getLast().data());
    }
}
