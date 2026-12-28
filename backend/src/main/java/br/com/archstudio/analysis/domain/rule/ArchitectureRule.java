package br.com.archstudio.analysis.domain.rule;

import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.analysis.domain.model.RuleCategory;
import br.com.archstudio.analysis.domain.model.Severity;

import java.util.Map;
import java.util.Set;

/**
 * Strategy evaluated by the analysis engine. New rules only need an implementation (usually through {@link Rule}) and
 * their texts; the engine, the scoring and the user interface pick them up automatically.
 */
public interface ArchitectureRule {

    String id();

    RuleCategory category();

    Severity severity();

    /** Quality dimensions penalised by a violation. */
    Set<QualityDimension> dimensions();

    /** Tunable thresholds with their default values. */
    Map<String, Double> parameters();

    void evaluate(RuleContext context);
}
