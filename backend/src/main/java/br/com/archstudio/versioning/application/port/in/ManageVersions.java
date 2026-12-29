package br.com.archstudio.versioning.application.port.in;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.versioning.domain.model.ArchitectureVersion;
import br.com.archstudio.versioning.domain.model.ModelDiff;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface ManageVersions {

    ArchitectureVersion publish(UUID projectId, String name, String description);

    /** Published inside the transaction that created the version (Observer). */
    record VersionPublished(ArchitectureVersion version) {
    }

    List<ArchitectureVersion> history(UUID projectId);

    ArchitectureVersion get(UUID projectId, UUID versionId);

    ArchitectureModel model(UUID projectId, UUID versionId);

    /** Brings the content of a version back to the working copy and publishes it as a new version. */
    ArchitectureVersion restore(UUID projectId, UUID versionId, String description);

    /** Starts a new project from the content of a version. Returns the identifier of the new project. */
    UUID duplicate(UUID projectId, UUID versionId, String projectName);

    /** A null version means the working copy. */
    Comparison compare(UUID projectId, UUID from, UUID to);

    /**
     */
    record Comparison(Side before, Side after, ModelDiff diff, List<String> resolvedRules, List<String> introducedRules) {
    }

    /**
     * @param monthlyCost       sum of the prices informed in the components, without currency
     * @param maxSustainableRps estimated entry rate at 70% utilisation of the bottleneck
     */
    record Side(ArchitectureVersion version, ArchitectureModel model, ArchitectureScore score,
                Map<Severity, Long> risks, BigDecimal monthlyCost, Double maxSustainableRps) {
    }
}
