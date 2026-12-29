package br.com.archstudio.resilience.domain.model;

/**
 * Heuristic indicators from 0 to 100. They describe the model, never the availability of a real system.
 *
 * <p>For {@code dependencyRisk}, {@code blastRadius} and {@code cascadingRisk} a higher value is worse. The formulas are
 * in {@code ResilienceScorer} and in docs/resilience.
 *
 * @param confidence percentage of the properties used by the formulas that were informed
 */
public record ResilienceIndicators(double resilience, double dependencyRisk, double blastRadius, double faultTolerance,
                                   double redundancy, double recoveryReadiness, double cascadingRisk, double confidence) {
}
