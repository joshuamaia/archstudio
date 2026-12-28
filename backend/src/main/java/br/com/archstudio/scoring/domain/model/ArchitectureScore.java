package br.com.archstudio.scoring.domain.model;

import br.com.archstudio.analysis.domain.model.QualityDimension;

import java.util.List;

/**
 * Heuristic score of a model.
 *
 * @param coverage percentage of the applicable checks that had enough information to be decided
 */
public record ArchitectureScore(double overall, double coverage, List<DimensionScore> dimensions) {

    /** {@code score} is null when no rule applied to the dimension; it then does not take part in the overall score. */
    public record DimensionScore(QualityDimension dimension, Double score, double coverage, double weight,
                                 List<Deduction> deductions) {
    }

    /** Points removed from a dimension by one rule. */
    public record Deduction(String ruleId, double points, int findings) {
    }
}
