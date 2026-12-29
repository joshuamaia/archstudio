package br.com.archstudio.resilience.application.port.out;

import br.com.archstudio.resilience.application.port.in.StudyResilience.ImpactComparison;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ImpactComparisonRepository {

    void insert(ImpactComparison comparison);

    List<ImpactComparison> findByProject(UUID projectId);

    Optional<ImpactComparison> find(UUID projectId, UUID id);

    boolean delete(UUID projectId, UUID id);

    void prune(UUID projectId, int keep);
}
