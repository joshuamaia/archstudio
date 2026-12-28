package br.com.archstudio.analysis.application.port.in;

import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.RuleCategory;
import br.com.archstudio.analysis.domain.model.Severity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Turns findings into text in the language of the request. */
public interface DescribeFindings {

    DescribedFinding describe(Finding finding);

    RuleText describe(String ruleId);

    record DescribedFinding(String ruleId, String name, RuleCategory category, Severity severity, FindingStatus status,
                            String message, String impact, String recommendation, String reference,
                            List<UUID> componentIds, List<UUID> connectionIds, Map<String, Object> evidence) {
    }

    record RuleText(String name, String description, String criteria, String impact, String recommendation,
                    String reference) {
    }
}
