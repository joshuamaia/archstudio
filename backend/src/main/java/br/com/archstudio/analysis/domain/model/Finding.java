package br.com.archstudio.analysis.domain.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Evidence holds the arguments of the localized message, never translated text. */
public record Finding(String ruleId, RuleCategory category, Severity severity, FindingStatus status,
                      List<UUID> componentIds, List<UUID> connectionIds, Map<String, Object> evidence) {
}
