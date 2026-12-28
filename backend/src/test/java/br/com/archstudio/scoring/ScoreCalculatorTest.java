package br.com.archstudio.scoring;

import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.Finding;
import br.com.archstudio.analysis.domain.model.FindingStatus;
import br.com.archstudio.analysis.domain.model.QualityDimension;
import br.com.archstudio.analysis.domain.model.RuleCategory;
import br.com.archstudio.analysis.domain.model.RuleOutcome;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.analysis.domain.rule.RuleRegistry;
import br.com.archstudio.analysis.domain.service.AnalysisEngine;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.scoring.domain.model.ScoreWeights;
import br.com.archstudio.scoring.domain.service.ScoreCalculator;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ScoreCalculatorTest {

    private static ArchitectureScore score(AnalysisReport report, ScoreWeights weights) {
        return ScoreCalculator.calculate(report, RuleRegistry.builtIn(), weights);
    }

    private static Finding finding(String rule, Severity severity, FindingStatus status) {
        return new Finding(rule, RuleCategory.SECURITY, severity, status, List.of(), List.of(), Map.of());
    }

    private static ArchitectureScore.DimensionScore dimension(ArchitectureScore s, QualityDimension d) {
        return s.dimensions().stream().filter(x -> x.dimension() == d).findFirst().orElseThrow();
    }

    @Test
    void penaltiesFollowTheDocumentedFormula() {
        // AR030 only affects SECURITY: HIGH (20) x confirmed (1) x (0.6 + 0.4 x 1/2) = 16 points.
        var report = new AnalysisReport(List.of(finding("AR030", Severity.HIGH, FindingStatus.CONFIRMED)),
                List.of(new RuleOutcome("AR030", RuleOutcome.State.VIOLATED, 2, 0, 1)), null);
        var security = dimension(score(report, ScoreWeights.defaults()), QualityDimension.SECURITY);

        assertThat(security.score()).isCloseTo(84, within(0.001));
        assertThat(security.deductions()).singleElement().satisfies(d -> assertThat(d.points()).isEqualTo(16));
    }

    @Test
    void dimensionsWithoutApplicableRulesAreExcludedInsteadOfPenalised() {
        var report = new AnalysisReport(List.of(), List.of(new RuleOutcome("AR030", RuleOutcome.State.PASSED, 3, 0, 0),
                new RuleOutcome("AR025", RuleOutcome.State.NOT_APPLICABLE, 0, 0, 0)), null);
        var s = score(report, ScoreWeights.defaults());

        assertThat(s.overall()).isEqualTo(100);
        assertThat(dimension(s, QualityDimension.RESILIENCE).score()).isNull();
    }

    @Test
    void missingInformationLowersCoverageAndNotTheScore() {
        var report = new AnalysisReport(List.of(finding("AR030", Severity.INFO, FindingStatus.INSUFFICIENT_INFORMATION)),
                List.of(new RuleOutcome("AR030", RuleOutcome.State.PASSED, 4, 1, 0)), null);
        var s = score(report, ScoreWeights.defaults());

        assertThat(s.overall()).isEqualTo(100);
        assertThat(s.coverage()).isEqualTo(75);
    }

    @Test
    void weightsChangeOnlyTheOverallScore() {
        var engine = new AnalysisEngine(RuleRegistry.builtIn());
        var report = engine.analyse(Models.template("distributed-monolith"), Map.of(), (r, c, t) -> { });
        Map<QualityDimension, Double> onlySecurity = new EnumMap<>(QualityDimension.class);
        for (QualityDimension d : QualityDimension.values()) {
            onlySecurity.put(d, d == QualityDimension.SECURITY ? 1d : 0d);
        }
        var s = score(report, new ScoreWeights(onlySecurity));

        assertThat(s.overall()).isEqualTo(dimension(s, QualityDimension.SECURITY).score());
        assertThat(s).isEqualTo(score(report, new ScoreWeights(onlySecurity)));
    }

    @Test
    void goodTemplatesScoreHigherThanFlawedOnes() {
        var engine = new AnalysisEngine(RuleRegistry.builtIn());
        double worstGood = Models.LIBRARY.templates().stream().filter(t -> !t.antipattern())
                .mapToDouble(t -> score(engine.analyse(t.model(), Map.of(), (r, c, x) -> { }), ScoreWeights.defaults()).overall())
                .min().orElseThrow();
        double bestFlawed = Models.LIBRARY.templates().stream().filter(t -> t.antipattern())
                .mapToDouble(t -> score(engine.analyse(t.model(), Map.of(), (r, c, x) -> { }), ScoreWeights.defaults()).overall())
                .max().orElseThrow();
        assertThat(worstGood).isGreaterThan(bestFlawed);
    }

    @Test
    void rejectsInvalidWeights() {
        assertThatThrownBy(() -> new ScoreWeights(Map.of(QualityDimension.SECURITY, -1d))).isInstanceOf(DomainException.class);
        Map<QualityDimension, Double> zero = new EnumMap<>(QualityDimension.class);
        for (QualityDimension d : QualityDimension.values()) {
            zero.put(d, 0d);
        }
        assertThatThrownBy(() -> new ScoreWeights(zero)).isInstanceOf(DomainException.class);
    }
}
