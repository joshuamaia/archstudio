package br.com.archstudio.scoring.domain.service;

import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.rule.ArchitectureRule;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.scoring.domain.model.ArchitectureScore.Deduction;
import br.com.archstudio.scoring.domain.model.ArchitectureScore.DimensionScore;
import br.com.archstudio.scoring.domain.model.ScoreWeights;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Turns an analysis report into scores. For each rule violated in a dimension the penalty is
 * {@code severity x certainty x (0.6 + 0.4 x prevalence)}, and penalties compound as
 * {@code 100 x Π(1 - penalty/100)}, so additional problems always cost points but never produce a negative score.
 */
public final class ScoreCalculator {

    private ScoreCalculator() {
    }

    public static ArchitectureScore calculate(AnalysisReport report, List<ArchitectureRule> rules, ScoreWeights weights) {
        Map<String, RuleOutcome> outcomes = report.outcomes().stream()
                .collect(Collectors.toMap(RuleOutcome::ruleId, o -> o));
        Map<String, List<Finding>> findings = report.findings().stream()
                .filter(f -> f.status() != FindingStatus.INSUFFICIENT_INFORMATION)
                .collect(Collectors.groupingBy(Finding::ruleId));

        List<DimensionScore> dimensions = new ArrayList<>();
        double weighted = 0;
        double totalWeight = 0;
        for (QualityDimension dimension : QualityDimension.values()) {
            List<RuleOutcome> applicable = rules.stream().filter(r -> r.dimensions().contains(dimension))
                    .map(r -> outcomes.get(r.id())).filter(o -> o != null && o.checked() > 0).toList();
            DimensionScore score = score(dimension, applicable, findings, weights.values().get(dimension));
            dimensions.add(score);
            if (score.score() != null) {
                weighted += score.score() * score.weight();
                totalWeight += score.weight();
            }
        }
        return new ArchitectureScore(totalWeight == 0 ? 0 : round(weighted / totalWeight),
                coverage(report.outcomes()), dimensions);
    }

    private static DimensionScore score(QualityDimension dimension, List<RuleOutcome> applicable,
                                        Map<String, List<Finding>> findings, double weight) {
        boolean decided = applicable.stream().anyMatch(o -> o.checked() > o.unknown());
        if (!decided) {
            return new DimensionScore(dimension, null, coverage(applicable), weight, List.of());
        }
        record Penalty(String ruleId, double value, int findings) {
        }
        List<Penalty> penalties = applicable.stream().filter(o -> findings.containsKey(o.ruleId())).map(o -> {
            List<Finding> own = findings.get(o.ruleId());
            double worst = own.stream().mapToDouble(f -> f.severity().penalty() * certainty(f.status())).max().orElse(0);
            double prevalence = Math.min(1, (double) o.violations() / o.checked());
            return new Penalty(o.ruleId(), worst * (0.6 + 0.4 * prevalence), own.size());
        }).filter(p -> p.value() > 0).sorted(Comparator.comparingDouble(Penalty::value).reversed()
                .thenComparing(Penalty::ruleId)).toList();

        double remaining = 100;
        List<Deduction> deductions = new ArrayList<>();
        for (Penalty p : penalties) {
            double points = remaining * p.value() / 100;
            remaining -= points;
            deductions.add(new Deduction(p.ruleId(), round(points), p.findings()));
        }
        return new DimensionScore(dimension, round(remaining), coverage(applicable), weight, deductions);
    }

    private static double certainty(FindingStatus status) {
        return switch (status) {
            case CONFIRMED -> 1;
            case POTENTIAL_RISK -> 0.6;
            case RECOMMENDATION -> 0.3;
            case INSUFFICIENT_INFORMATION -> 0;
        };
    }

    private static double coverage(List<RuleOutcome> outcomes) {
        int checked = outcomes.stream().mapToInt(RuleOutcome::checked).sum();
        int unknown = outcomes.stream().mapToInt(RuleOutcome::unknown).sum();
        return checked == 0 ? 0 : round(100.0 * (checked - unknown) / checked);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
