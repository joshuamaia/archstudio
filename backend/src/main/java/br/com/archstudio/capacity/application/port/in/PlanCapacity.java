package br.com.archstudio.capacity.application.port.in;

import br.com.archstudio.capacity.domain.model.CapacityParameters;
import br.com.archstudio.capacity.domain.model.CapacityResult;
import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PlanCapacity {

    /** Calculates without storing. Used while the user moves the parameters. */
    CapacityResult preview(UUID projectId, UUID versionId, CapacityParameters parameters);

    CapacityResult calculate(ArchitectureModel model, CapacityParameters parameters);

    CapacityPlan save(UUID projectId, UUID versionId, String name, CapacityParameters parameters);

    List<CapacityPlan> list(UUID projectId);

    void delete(UUID projectId, UUID id);

    record CapacityPlan(UUID id, UUID projectId, UUID snapshotId, Integer versionNumber, String name,
                        CapacityParameters parameters, CapacityResult result, Instant createdAt) {
    }
}
