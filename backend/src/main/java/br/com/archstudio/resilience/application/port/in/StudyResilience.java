package br.com.archstudio.resilience.application.port.in;

import br.com.archstudio.resilience.domain.model.BlastRadius;
import br.com.archstudio.resilience.domain.model.DependencyReport;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;
import br.com.archstudio.resilience.domain.model.ResiliencePattern;
import br.com.archstudio.resilience.domain.model.ResiliencePolicy;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationResult.Summary;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface StudyResilience {

    /** Dependencies, mechanisms and indicators of the working copy ({@code versionId} null) or of a version. */
    Overview overview(UUID projectId, UUID versionId);

    ResilienceIndicators indicators(ArchitectureModel model);

    /** Writes mechanisms into the working copy, with the same concurrency control of the designer. */
    long configure(UUID projectId, List<ResiliencePolicy> policies, long revision);

    /** Reach of a stored simulation. */
    BlastRadius impact(UUID projectId, UUID executionId);

    /** Same failure on two architectures: two versions, or the same one with and without mechanisms. */
    ImpactComparison compare(UUID projectId, CompareScenario command);

    List<ImpactComparison> comparisons(UUID projectId);

    ImpactComparison comparison(UUID projectId, UUID id);

    void deleteComparison(UUID projectId, UUID id);

    String impactReport(UUID projectId, UUID executionId);

    String comparisonReport(UUID projectId, UUID id);

    /** @param applicable patterns that make sense for each component and connection */
    record Overview(DependencyReport dependencies, ResilienceIndicators indicators, List<ResiliencePolicy> policies,
                    Map<UUID, List<ResiliencePattern>> applicable) {
    }

    /**
     * @param versionId         null for the working copy
     * @param withoutMechanisms true to switch every mechanism off before applying {@code policies}
     */
    record Variant(UUID versionId, boolean withoutMechanisms, List<ResiliencePolicy> policies) {
        public Variant {
            policies = policies == null ? List.of() : List.copyOf(policies);
        }
    }

    record CompareScenario(String name, SimulationConfig config, Variant left, Variant right) {
    }

    record Side(Variant variant, Integer versionNumber, Summary summary, BlastRadius impact, ResilienceIndicators indicators) {
    }

    record ImpactComparison(UUID id, UUID projectId, String name, SimulationConfig config, Side left, Side right,
                            Instant createdAt) {
    }
}
