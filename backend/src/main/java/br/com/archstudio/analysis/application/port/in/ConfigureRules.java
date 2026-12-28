package br.com.archstudio.analysis.application.port.in;

import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.analysis.domain.rule.ArchitectureRule;

import java.util.List;
import java.util.Map;

public interface ConfigureRules {

    List<ConfiguredRule> rules();

    ConfiguredRule configure(String ruleId, boolean enabled, Severity severityOverride, Map<String, Double> parameters,
                             long revision);

    record ConfiguredRule(ArchitectureRule rule, RuleConfiguration configuration) {
    }
}
