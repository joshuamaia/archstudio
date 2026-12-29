package br.com.archstudio.simulation.application.port.in;

import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.Frame;
import br.com.archstudio.simulation.domain.model.SimulationResult.Summary;
import br.com.archstudio.simulation.domain.service.SimulationEngine;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public interface SimulateArchitecture {

    /**
     * Runs a simulation and stores it. {@code onStart} receives the identifier before the first frame, which allows the
     * caller to cancel. Throws {@link java.util.concurrent.CancellationException} when cancelled.
     */
    SimulationExecution run(RunSimulation command, Consumer<SimulationExecution> onStart, SimulationEngine.Observer observer);

    void cancel(UUID projectId, UUID executionId);

    /** Without frames. */
    List<SimulationExecution> history(UUID projectId, int limit);

    SimulationExecution get(UUID projectId, UUID executionId);

    List<Event> events(UUID projectId, UUID executionId);

    void delete(UUID projectId, UUID executionId);

    List<Scenario> scenarios(UUID projectId);

    Scenario saveScenario(UUID projectId, UUID scenarioId, String name, SimulationConfig config, long revision);

    void deleteScenario(UUID projectId, UUID scenarioId);

    /** Published after a simulation finishes and is stored (Observer). */
    record SimulationCompleted(SimulationExecution execution, List<Event> events) {
    }

    enum Status { RUNNING, COMPLETED, CANCELLED, FAILED }

    record RunSimulation(UUID projectId, UUID versionId, UUID scenarioId, String name, SimulationConfig config) {
    }

    record SimulationExecution(UUID id, UUID projectId, UUID snapshotId, UUID versionId, Integer versionNumber,
                               UUID scenarioId, String name, Status status, SimulationConfig config, Summary summary,
                               List<Frame> frames, Long durationMs, Instant createdAt) {

        public SimulationExecution finished(Status newStatus, Summary newSummary, List<Frame> newFrames, long elapsedMs) {
            return new SimulationExecution(id, projectId, snapshotId, versionId, versionNumber, scenarioId, name,
                    newStatus, config, newSummary, newFrames, elapsedMs, createdAt);
        }
    }

    record Scenario(UUID id, UUID projectId, String name, SimulationConfig config, Instant updatedAt, long revision) {
    }
}
