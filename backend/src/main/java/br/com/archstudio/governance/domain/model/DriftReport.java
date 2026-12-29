package br.com.archstudio.governance.domain.model;

import br.com.archstudio.versioning.domain.model.ModelDiff;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Distance between the working copy and a reference version, seen from the decisions.
 *
 * @param referenceVersion null when no version was published yet
 */
public record DriftReport(UUID referenceVersionId, Integer referenceVersion, ModelDiff diff, double score,
                          List<AffectedDecision> decisions, List<UUID> changesWithoutDecision, Map<UUID, String> names) {

    /**
     * @param changedIds linked components and connections that changed
     * @param hits       conditions that are true now; empty means that the change needs no review according to the triggers
     */
    public record AffectedDecision(UUID decisionId, int number, String title, List<UUID> changedIds, List<Hit> hits) {
    }
}
