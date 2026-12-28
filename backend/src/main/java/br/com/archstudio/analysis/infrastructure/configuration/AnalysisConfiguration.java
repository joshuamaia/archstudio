package br.com.archstudio.analysis.infrastructure.configuration;

import br.com.archstudio.analysis.domain.rule.ArchitectureRule;
import br.com.archstudio.analysis.domain.rule.RuleRegistry;
import br.com.archstudio.analysis.domain.service.AnalysisEngine;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.stream.Stream;

@Configuration
class AnalysisConfiguration {

    /** Any extra {@link ArchitectureRule} bean joins the built-in rules. */
    @Bean
    AnalysisEngine analysisEngine(ObjectProvider<ArchitectureRule> additionalRules) {
        return new AnalysisEngine(Stream.concat(RuleRegistry.builtIn().stream(), additionalRules.stream()).toList());
    }
}
