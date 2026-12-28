package br.com.archstudio.analysis.application.port.out;

import br.com.archstudio.analysis.domain.model.AnalysisExecution;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface AnalysisRepository {

    void insert(AnalysisExecution execution);

    /** Most recent first. Findings are included. */
    List<AnalysisExecution> findByProject(UUID projectId, int limit);

    Optional<AnalysisExecution> find(UUID projectId, UUID executionId);

    /** Removes the oldest executions beyond {@code keep}. */
    void prune(UUID projectId, int keep);

    Map<String, RuleConfiguration> configurations();

    RuleConfiguration save(RuleConfiguration configuration, Instant now);
}
