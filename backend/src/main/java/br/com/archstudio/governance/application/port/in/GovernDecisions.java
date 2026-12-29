package br.com.archstudio.governance.application.port.in;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.decision.domain.model.DecisionRecord;
import br.com.archstudio.governance.domain.model.DecisionConflict;
import br.com.archstudio.governance.domain.model.DecisionEvidence;
import br.com.archstudio.governance.domain.model.DriftReport;
import br.com.archstudio.governance.domain.model.GovernanceAssessment;
import br.com.archstudio.governance.domain.model.GovernanceEvent;
import br.com.archstudio.governance.domain.model.GovernanceMetrics;
import br.com.archstudio.governance.domain.model.ReviewAlert;
import br.com.archstudio.governance.domain.model.ReviewAlert.Resolution;
import br.com.archstudio.governance.domain.model.ReviewAlert.Source;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationCompleted;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Keeps decisions and architecture together. It raises questions; only people answer them. */
public interface GovernDecisions {

    /** Checks every accepted decision against the working copy, updates the alerts and stores the numbers. */
    GovernanceMetrics evaluate(UUID projectId, Source source);

    Panel panel(UUID projectId);

    /** @param versionId reference version; null uses the oldest one referenced by a decision in force, or the latest */
    DriftReport drift(UUID projectId, UUID versionId);

    Matrix matrix(UUID projectId);

    /** @param decisionId null for the whole project */
    List<ReviewAlert> alerts(UUID projectId, UUID decisionId, boolean onlyOpen);

    ReviewAlert acknowledge(UUID projectId, UUID alertId);

    ReviewAlert close(UUID projectId, UUID alertId, Resolution resolution, String note);

    DecisionRecord startReview(UUID projectId, UUID decisionId, String note);

    /**
     * Closes the open alerts of the decision and records the review.
     *
     * @param versionId new reference version; null takes the latest published one
     */
    DecisionRecord completeReview(UUID projectId, UUID decisionId, Resolution resolution, UUID versionId, String note);

    List<DecisionEvidence> evidence(UUID projectId, UUID decisionId);

    /** @param decisionId null for the whole project */
    List<GovernanceEvent> events(UUID projectId, UUID decisionId, int limit);

    /** Turns the result of a simulation into evidence for the decisions that made promises about that failure. */
    List<DecisionEvidence> judge(SimulationCompleted simulation);

    record Panel(GovernanceMetrics metrics, List<ReviewAlert> alerts, List<GovernanceAssessment> history) {
    }

    enum Gap {
        NO_COMPONENTS, NO_OWNER, NO_TRIGGERS,
        /** Decided or last reviewed more than 180 days ago. */
        OLD_REVIEW,
        /** Linked elements changed after the reference version. */
        ARCHITECTURE_MOVED_ON,
        /** An assumption expired or a strict rule is being contradicted. */
        ASSUMPTION_NOT_MET
    }

    record RiskRef(String ruleId, String name, Severity severity) {
    }

    /** @param componentIds linked components that exist in the working copy, including the ones reached by name */
    record Row(DecisionRecord decision, Integer referenceVersion, List<UUID> componentIds, List<UUID> connectionIds,
               List<RiskRef> risks, List<ReviewAlert> alerts, Set<Gap> gaps) {
    }

    record ComponentRow(UUID componentId, String name, String type, String technology, String criticality, boolean critical,
                        List<UUID> decisionIds) {
    }

    record Matrix(List<Row> decisions, List<ComponentRow> components, List<DecisionConflict> conflicts) {
    }
}
