package br.com.archstudio.advisor;

import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort;
import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort.Conversation;
import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort.Turn;
import br.com.archstudio.advisor.application.port.out.DraftParser;
import br.com.archstudio.advisor.domain.model.AdvisorOptions;
import br.com.archstudio.advisor.infrastructure.adapter.out.ollama.OllamaArchitectureAdvisorAdapter;
import br.com.archstudio.advisor.infrastructure.configuration.AiProperties;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.support.FakeOllama;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OllamaAdapterTest {

    private final FakeOllama ollama = new FakeOllama();
    private final ArchitectureAdvisorPort adapter = adapter(ollama.url());

    private static ArchitectureAdvisorPort adapter(String url) {
        return new OllamaArchitectureAdvisorAdapter(new AiProperties(true, url, "qwen3:8b", 8192, 0.2, 2048, 180, "5m", 1));
    }

    private static AdvisorOptions options(int timeout) {
        return new AdvisorOptions(true, "qwen3:8b", 8192, 0.2, 2048, timeout);
    }

    private static final Conversation HELLO = new Conversation("system", List.of(new Turn(true, "hi")));

    @AfterEach
    void close() {
        ollama.close();
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void streamsTokensAndReportsUsage() {
        List<String> received = Collections.synchronizedList(new ArrayList<>());
        var completion = adapter.generate(HELLO, options(30), null, received::add, () -> false);

        assertThat(received).containsExactly("Scale ", "[C1]", " first.");
        assertThat(completion.text()).isEqualTo("Scale [C1] first.");
        assertThat(completion.promptTokens()).isEqualTo(120);
        assertThat(completion.completionTokens()).isEqualTo(34);
    }

    @Test
    void sendsTheConfiguredParameters() {
        adapter.generate(HELLO, options(30), DraftParser.SCHEMA, t -> { }, () -> false);
        assertThat(ollama.requests).singleElement().satisfies(r -> assertThat(r.replace(" ", ""))
                .contains("\"model\":\"qwen3:8b\"", "\"num_ctx\":8192", "\"temperature\":0.2", "\"num_predict\":2048",
                        "\"keep_alive\":\"5m\"", "\"think\":false", "\"stream\":true", "\"format\":{"));
    }

    @Test
    void listsInstalledModels() {
        assertThat(adapter.models()).first().satisfies(m -> {
            assertThat(m.name()).isEqualTo("qwen3:8b");
            assertThat(m.quantization()).isEqualTo("Q4_K_M");
        });
    }

    @Test
    void timeoutStopsTheGeneration() throws Exception {
        ollama.tokens = Collections.nCopies(200, "x");
        ollama.delayMillis = 100;
        assertCode(() -> adapter.generate(HELLO, options(5), null, t -> { }, () -> false), "ai-timeout");
        Thread.sleep(500);
        assertThat(ollama.clientDisconnected).isTrue();
    }

    @Test
    void cancellationClosesTheConnection() throws Exception {
        ollama.tokens = Collections.nCopies(200, "x");
        ollama.delayMillis = 50;
        AtomicBoolean cancelled = new AtomicBoolean();
        assertThatThrownBy(() -> adapter.generate(HELLO, options(60), null, t -> cancelled.set(true), cancelled::get))
                .isInstanceOf(CancellationException.class);
        Thread.sleep(500);
        assertThat(ollama.clientDisconnected).isTrue();
    }

    @Test
    void translatesFailures() {
        ollama.status = 404;
        assertCode(() -> adapter.generate(HELLO, options(30), null, t -> { }, () -> false), "ai-model-missing");
        ollama.status = 500;
        assertCode(() -> adapter.generate(HELLO, options(30), null, t -> { }, () -> false), "ai-invalid-response");
        var offline = adapter("http://localhost:1");
        assertCode(offline::models, "ai-unreachable");
        assertCode(() -> offline.generate(HELLO, options(30), null, t -> { }, () -> false), "ai-unreachable");
    }

    @Test
    void unloadAsksForZeroKeepAlive() {
        adapter.unload("qwen3:8b");
        assertThat(ollama.requests).singleElement().satisfies(r -> assertThat(r).contains("\"keep_alive\":\"0\""));
    }
}
