package br.com.archstudio.advisor.infrastructure.adapter.out.ollama;

import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort;
import br.com.archstudio.advisor.domain.model.AdvisorOptions;
import br.com.archstudio.shared.domain.exception.DomainException;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Null object used while the integration is turned off. It never fabricates an answer. */
public class DisabledArchitectureAdvisorAdapter implements ArchitectureAdvisorPort {

    @Override
    public boolean configured() {
        return false;
    }

    @Override
    public List<LocalModel> models() {
        return List.of();
    }

    @Override
    public Completion generate(Conversation conversation, AdvisorOptions options, String jsonSchema,
                               Consumer<String> onToken, BooleanSupplier cancelled) {
        throw DomainException.unavailable("ai-disabled", "The AI advisor is disabled");
    }

    @Override
    public void unload(String model) {
        // Nothing is loaded.
    }
}
