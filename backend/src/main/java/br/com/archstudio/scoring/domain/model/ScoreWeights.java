package br.com.archstudio.scoring.domain.model;

import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.shared.domain.exception.DomainException;

import java.util.EnumMap;
import java.util.Map;

/** Relative importance of each dimension. Only the proportions matter; they do not need to add up to 100. */
public record ScoreWeights(Map<QualityDimension, Double> values) {

    public ScoreWeights {
        Map<QualityDimension, Double> complete = new EnumMap<>(QualityDimension.class);
        for (QualityDimension d : QualityDimension.values()) {
            Double value = values == null ? null : values.get(d);
            double weight = value == null ? 1 : value;
            if (!Double.isFinite(weight) || weight < 0 || weight > 10) {
                throw DomainException.invalid("invalid-weight", "Weights must be between 0 and 10");
            }
            complete.put(d, weight);
        }
        if (complete.values().stream().mapToDouble(Double::doubleValue).sum() <= 0) {
            throw DomainException.invalid("invalid-weight", "At least one weight must be greater than zero");
        }
        values = complete;
    }

    public static ScoreWeights defaults() {
        return new ScoreWeights(Map.of(QualityDimension.RESILIENCE, 1.5, QualityDimension.SECURITY, 1.5,
                QualityDimension.AVAILABILITY, 1.25));
    }
}
