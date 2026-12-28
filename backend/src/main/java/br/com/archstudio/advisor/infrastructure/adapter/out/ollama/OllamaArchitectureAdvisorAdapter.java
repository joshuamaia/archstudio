package br.com.archstudio.advisor.infrastructure.adapter.out.ollama;

import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort;
import br.com.archstudio.advisor.domain.model.AdvisorOptions;
import br.com.archstudio.advisor.infrastructure.configuration.AiProperties;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.Disposable;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Spring AI client for a local Ollama server. Prompts and answers are never written to the log. */
public class OllamaArchitectureAdvisorAdapter implements ArchitectureAdvisorPort {

    private static final Logger LOG = LoggerFactory.getLogger(OllamaArchitectureAdvisorAdapter.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration QUERY_TIMEOUT = Duration.ofSeconds(5);
    private static final long POLL_MILLIS = 200;

    private final String url;
    private final String keepAlive;
    /** Shared client for short queries. */
    private final OllamaApi queries;

    public OllamaArchitectureAdvisorAdapter(AiProperties properties) {
        this.url = properties.url().replaceAll("/$", "");
        this.keepAlive = properties.keepAlive();
        this.queries = api(httpClient());
    }

    private static HttpClient httpClient() {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private OllamaApi api(HttpClient http) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(QUERY_TIMEOUT);
        return OllamaApi.builder().baseUrl(url).restClientBuilder(RestClient.builder().requestFactory(requests))
                .webClientBuilder(WebClient.builder().clientConnector(new JdkClientHttpConnector(http))).build();
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public List<LocalModel> models() {
        try {
            return queries.listModels().models().stream().map(m -> new LocalModel(m.name(), m.size() == null ? 0 : m.size(),
                    m.details() == null ? null : m.details().parameterSize(),
                    m.details() == null ? null : m.details().quantizationLevel())).toList();
        } catch (RuntimeException e) {
            LOG.debug("Ollama is not reachable: {}", e.getClass().getSimpleName());
            throw DomainException.unavailable("ai-unreachable", "Ollama is not reachable");
        }
    }

    @Override
    public Completion generate(Conversation conversation, AdvisorOptions options, String jsonSchema,
                               Consumer<String> onToken, BooleanSupplier cancelled) {
        OllamaChatOptions.Builder builder = OllamaChatOptions.builder();
        builder.model(options.model());
        builder.numCtx(options.contextTokens());
        builder.temperature(options.temperature());
        builder.numPredict(options.maxOutputTokens());
        builder.keepAlive(keepAlive);
        builder.disableThinking();
        if (jsonSchema != null) {
            builder.outputSchema(jsonSchema);
        }
        OllamaChatOptions chatOptions = builder.build();
        HttpClient http = httpClient();
        try {
            return generate(OllamaChatModel.builder().ollamaApi(api(http)).options(chatOptions).build(), conversation,
                    chatOptions, options, onToken, cancelled);
        } finally {
            // Cancelling the reactive subscription is not enough: the JDK client keeps reading the response, and Ollama
            // only stops generating when the connection is closed. Hence one client per inference.
            http.shutdownNow();
        }
    }

    private static Completion generate(OllamaChatModel model, Conversation conversation, OllamaChatOptions chatOptions,
                                       AdvisorOptions options, Consumer<String> onToken, BooleanSupplier cancelled) {
        StringBuilder text = new StringBuilder();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<ChatResponse> lastChunk = new AtomicReference<>();
        CountDownLatch finished = new CountDownLatch(1);
        long start = System.nanoTime();
        Disposable subscription = model.stream(new Prompt(messages(conversation), chatOptions)).subscribe(chunk -> {
            lastChunk.set(chunk);
            String piece = chunk.getResult() == null ? null : chunk.getResult().getOutput().getText();
            if (piece != null && !piece.isEmpty()) {
                text.append(piece);
                onToken.accept(piece);
            }
        }, error -> {
            failure.set(error);
            finished.countDown();
        }, finished::countDown);

        await(finished, subscription, cancelled, start + TimeUnit.SECONDS.toNanos(options.timeoutSeconds()));
        if (failure.get() != null) {
            throw translate(failure.get());
        }
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        var usage = lastChunk.get() == null ? null : lastChunk.get().getMetadata().getUsage();
        Integer prompt = usage == null || usage.getPromptTokens() == null || usage.getPromptTokens() == 0 ? null : usage.getPromptTokens();
        Integer completion = usage == null || usage.getCompletionTokens() == null || usage.getCompletionTokens() == 0
                ? null : usage.getCompletionTokens();
        LOG.info("Inference finished: model={} durationMs={} promptTokens={} completionTokens={}", options.model(), elapsed,
                prompt, completion);
        return new Completion(text.toString(), prompt, completion, elapsed);
    }

    private static void await(CountDownLatch finished, Disposable subscription, BooleanSupplier cancelled, long deadline) {
        try {
            while (!finished.await(POLL_MILLIS, TimeUnit.MILLISECONDS)) {
                if (cancelled.getAsBoolean()) {
                    subscription.dispose();
                    throw new CancellationException();
                }
                if (System.nanoTime() > deadline) {
                    subscription.dispose();
                    throw DomainException.unavailable("ai-timeout", "The model did not finish within the configured time");
                }
            }
        } catch (InterruptedException e) {
            subscription.dispose();
            Thread.currentThread().interrupt();
            throw new CancellationException();
        }
    }

    private static RuntimeException translate(Throwable error) {
        if (error instanceof CancellationException cancellation) {
            return cancellation;
        }
        LOG.warn("Inference failed: {}", error.getClass().getSimpleName());
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof WebClientResponseException.NotFound
                    || t instanceof RestClientResponseException r && r.getStatusCode().value() == 404) {
                return DomainException.unavailable("ai-model-missing", "The configured model is not installed in Ollama");
            }
            if (t instanceof java.net.ConnectException || t instanceof java.net.http.HttpConnectTimeoutException) {
                return DomainException.unavailable("ai-unreachable", "Ollama is not reachable");
            }
        }
        return DomainException.unavailable("ai-invalid-response", "The model could not produce a valid answer");
    }

    private static List<Message> messages(Conversation conversation) {
        List<Message> messages = new ArrayList<>();
        if (!conversation.system().isBlank()) {
            messages.add(new SystemMessage(conversation.system()));
        }
        conversation.turns().forEach(t -> messages.add(t.user() ? new UserMessage(t.text()) : new AssistantMessage(t.text())));
        return messages;
    }

    @Override
    public void unload(String model) {
        try {
            queries.chat(OllamaApi.ChatRequest.builder(model).messages(List.of()).stream(false).keepAlive("0").build());
        } catch (RuntimeException e) {
            LOG.debug("Model could not be unloaded: {}", e.getClass().getSimpleName());
        }
    }
}
