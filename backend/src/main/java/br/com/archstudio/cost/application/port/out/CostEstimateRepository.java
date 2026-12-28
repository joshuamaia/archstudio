package br.com.archstudio.cost.application.port.out;

import br.com.archstudio.cost.application.port.in.EstimateCosts.CostEstimate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CostEstimateRepository {

    void insert(CostEstimate estimate);

    Optional<CostEstimate> find(UUID id);

    List<CostEstimate> findByProject(UUID projectId, int limit);

    boolean delete(UUID projectId, UUID id);
}
