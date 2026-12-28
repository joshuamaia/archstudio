package br.com.archstudio.analysis.application.usecase;

import br.com.archstudio.analysis.application.port.in.DescribeFindings;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.shared.application.port.Localization;
import org.springframework.stereotype.Service;

@Service
class FindingDescriber implements DescribeFindings {

    private final Localization localization;

    FindingDescriber(Localization localization) {
        this.localization = localization;
    }

    @Override
    public DescribedFinding describe(Finding f) {
        RuleText text = describe(f.ruleId());
        String template = f.status() == FindingStatus.INSUFFICIENT_INFORMATION ? "unknown" : key(f.ruleId(), "message");
        return new DescribedFinding(f.ruleId(), text.name(), f.category(), f.severity(), f.status(),
                localization.text(template, f.evidence()), text.impact(), text.recommendation(), text.reference(),
                f.componentIds(), f.connectionIds(), f.evidence());
    }

    @Override
    public RuleText describe(String ruleId) {
        return new RuleText(localization.text(key(ruleId, "name")), localization.text(key(ruleId, "description")),
                localization.text(key(ruleId, "criteria")), localization.text(key(ruleId, "impact")),
                localization.text(key(ruleId, "recommendation")), localization.text(key(ruleId, "reference")));
    }

    private static String key(String ruleId, String field) {
        return "rule." + ruleId + "." + field;
    }
}
