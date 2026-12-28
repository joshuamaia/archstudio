package br.com.archstudio.advisor.application.port.out;

import br.com.archstudio.advisor.domain.model.AdvisorOptions;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Language model used by the advisor. The application works without any real implementation. */
public interface ArchitectureAdvisorPort {

    /** False when the integration was turned off by the administrator. */
    boolean configured();

    /** Models installed in the local server. Fails with an "unavailable" exception when it cannot be reached. */
    List<LocalModel> models();

    /**
     * Generates an answer and blocks until it ends, streaming each piece to {@code onToken}.
     *
     * @param jsonSchema when informed, the answer must be a JSON object with this shape
     * @throws java.util.concurrent.CancellationException when {@code cancelled} becomes true
     */
    Completion generate(Conversation conversation, AdvisorOptions options, String jsonSchema, Consumer<String> onToken,
                        BooleanSupplier cancelled);

    /** Frees the memory used by a model. Best effort. */
    void unload(String model);

    record Conversation(String system, List<Turn> turns) {
    }

    record Turn(boolean user, String text) {
    }

    record Completion(String text, Integer promptTokens, Integer completionTokens, long durationMs) {
    }

    record LocalModel(String name, long sizeBytes, String parameterSize, String quantization) {
    }
}
