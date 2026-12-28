package br.com.archstudio.advisor.infrastructure.configuration;

import br.com.archstudio.advisor.application.port.out.ArchitectureAdvisorPort;
import br.com.archstudio.advisor.application.usecase.AdvisorDefaults;
import br.com.archstudio.advisor.domain.model.AdvisorOptions;
import br.com.archstudio.advisor.infrastructure.adapter.out.ollama.DisabledArchitectureAdvisorAdapter;
import br.com.archstudio.advisor.infrastructure.adapter.out.ollama.OllamaArchitectureAdvisorAdapter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class AiConfiguration {

    @Bean
    AdvisorDefaults advisorDefaults(AiProperties p) {
        return new AdvisorDefaults(new AdvisorOptions(true, p.model(), p.numCtx(), p.temperature(), p.numPredict(),
                p.timeoutSeconds()), p.maxConcurrentRequests());
    }

    /** Creating the client does not open any connection, so the application starts without Ollama. */
    @Configuration
    @ConditionalOnBooleanProperty("archstudio.ai.enabled")
    static class Enabled {
        @Bean
        ArchitectureAdvisorPort ollamaArchitectureAdvisor(AiProperties properties) {
            return new OllamaArchitectureAdvisorAdapter(properties);
        }
    }

    @Configuration
    @ConditionalOnBooleanProperty(name = "archstudio.ai.enabled", havingValue = false, matchIfMissing = true)
    static class Disabled {
        @Bean
        ArchitectureAdvisorPort disabledArchitectureAdvisor() {
            return new DisabledArchitectureAdvisorAdapter();
        }
    }
}
