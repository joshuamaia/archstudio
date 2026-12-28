package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.analysis.domain.model.RuleCategory;
import br.com.archstudio.analysis.domain.model.Severity;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Rule defined by data plus an evaluation function. */
record Rule(String id, RuleCategory category, Severity severity, Set<QualityDimension> dimensions,
            Map<String, Double> parameters, Consumer<RuleContext> evaluation) implements ArchitectureRule {

    @Override
    public void evaluate(RuleContext context) {
        evaluation.accept(context);
    }
}
