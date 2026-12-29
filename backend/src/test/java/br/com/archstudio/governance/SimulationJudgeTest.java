package br.com.archstudio.governance;

import br.com.archstudio.decision.domain.model.ReviewTrigger;
import br.com.archstudio.decision.domain.model.ReviewTrigger.Type;
import br.com.archstudio.governance.domain.model.DecisionEvidence.Outcome;
import br.com.archstudio.governance.domain.service.SimulationJudge;
import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.simulation.domain.model.ImpactLevel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static br.com.archstudio.support.Models.id;
import static org.assertj.core.api.Assertions.assertThat;

/** "Payment must keep working, at least partially, while notifications are down." */
class SimulationJudgeTest {

    private static BlastRadius impact(ImpactLevel payment) {
        return new BlastRadius(List.of(id("notify")), List.of(), List.of(), List.of(), 0,
                payment == null ? Map.of() : Map.of(id("payment"), payment), Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                Map.of(id("payment"), "Payment", id("notify"), "Notifications"));
    }

    private static ReviewTrigger promise(UUID failing, String level) {
        return new ReviewTrigger(null, Type.SIMULATION, id("payment"), null, failing, null, level, null, true, "");
    }

    private static Outcome judge(ReviewTrigger t, ImpactLevel observed) {
        return SimulationJudge.judge(t, impact(observed), UUID.randomUUID(), "Run", null).map(SimulationJudge.Verdict::outcome).orElse(null);
    }

    @Test
    void comparesThePromiseWithTheResult() {
        var t = promise(id("notify"), null);
        assertThat(judge(t, ImpactLevel.DEGRADED)).isEqualTo(Outcome.CONFIRMED);
        assertThat(judge(t, ImpactLevel.HIGH_RISK)).isEqualTo(Outcome.VIOLATED);
        assertThat(judge(t, ImpactLevel.UNAVAILABLE)).isEqualTo(Outcome.VIOLATED);
        assertThat(judge(t, ImpactLevel.UNDETERMINED)).isEqualTo(Outcome.INCONCLUSIVE);
        assertThat(judge(t, null)).isEqualTo(Outcome.INCONCLUSIVE);
        assertThat(judge(promise(id("notify"), "OPERATIONAL"), ImpactLevel.DEGRADED)).isEqualTo(Outcome.VIOLATED);
    }

    @Test
    void ignoresFailuresThatTheDecisionDoesNotMention() {
        assertThat(judge(promise(id("search"), null), ImpactLevel.UNAVAILABLE)).isNull();
        assertThat(judge(promise(null, null), ImpactLevel.UNAVAILABLE)).as("any failure of something else").isEqualTo(Outcome.VIOLATED);
    }

    @Test
    void otherTriggersOfTheSameDecisionAreSkipped() {
        assertThat(judge(new ReviewTrigger(null, Type.SERVICE_ADDED, null, null, null, null, null, null, false, ""), ImpactLevel.UNAVAILABLE)).isNull();
    }

    @Test
    void theEvidenceNamesTheSimulation() {
        var verdict = SimulationJudge.judge(promise(id("notify"), null), impact(ImpactLevel.UNAVAILABLE), id("run"), "Notifications down", 2).orElseThrow();
        assertThat(verdict.hit().evidence().simulationName()).isEqualTo("Notifications down");
        assertThat(verdict.hit().evidence().names()).containsValues("Payment", "Notifications");
        assertThat(verdict.hit().evidence().observed()).isEqualTo("UNAVAILABLE");
    }
}
