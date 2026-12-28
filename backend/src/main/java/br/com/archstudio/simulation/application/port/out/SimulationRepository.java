package br.com.archstudio.simulation.application.port.out;

import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.Scenario;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationExecution;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SimulationRepository {

    void insert(SimulationExecution execution);

    void finish(SimulationExecution execution, List<Event> events);

    List<SimulationExecution> findByProject(UUID projectId, int limit);

    Optional<SimulationExecution> find(UUID projectId, UUID id);

    List<Event> events(UUID executionId);

    boolean delete(UUID projectId, UUID id);

    void prune(UUID projectId, int keep);

    /** Marks executions interrupted by a shutdown. */
    int failRunning();

    List<Scenario> scenarios(UUID projectId);

    Scenario save(Scenario scenario, Instant now);

    boolean deleteScenario(UUID projectId, UUID id);
}
