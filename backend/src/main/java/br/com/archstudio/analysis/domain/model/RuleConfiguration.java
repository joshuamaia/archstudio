package br.com.archstudio.analysis.domain.model;

import java.util.Map;

public record RuleConfiguration(String ruleId, boolean enabled, Severity severityOverride, Map<String, Double> parameters,
                                long revision) {

    public static RuleConfiguration defaults(String ruleId) {
        return new RuleConfiguration(ruleId, true, null, Map.of(), 0);
    }
}
