package br.com.archstudio.cost.application.port.in;

import br.com.archstudio.cost.domain.model.CostParameters;
import br.com.archstudio.cost.domain.model.CostResult;
import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface EstimateCosts {

    CostResult preview(UUID projectId, UUID versionId, CostParameters parameters);

    CostResult calculate(ArchitectureModel model, CostParameters parameters);

    CostEstimate save(UUID projectId, UUID versionId, String name, CostParameters parameters);

    List<CostEstimate> list(UUID projectId);

    /** Compares stored estimates of any project. Refuses different currencies instead of converting them. */
    CostComparison compare(UUID leftId, UUID rightId);

    void delete(UUID projectId, UUID id);

    record CostEstimate(UUID id, UUID projectId, UUID snapshotId, Integer versionNumber, String name,
                        CostParameters parameters, CostResult result, Instant createdAt) {
    }

    record CostComparison(CostEstimate left, CostEstimate right, BigDecimal monthlyDifference,
                          BigDecimal percentageDifference) {
    }
}
