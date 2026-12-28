package br.com.archstudio.designer.infrastructure.configuration;

import br.com.archstudio.designer.domain.service.ArchitectureValidator;
import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class DesignerConfiguration {

    @Bean
    ArchitectureValidator architectureValidator(ArchStudioProperties properties) {
        return new ArchitectureValidator(properties.limits().maxComponents(), properties.limits().maxConnections());
    }
}
