package br.com.archstudio.simulation.application.usecase;

import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture;
import br.com.archstudio.simulation.application.port.out.SimulationRepository;
import br.com.archstudio.simulation.domain.model.SimulationConfig;
import br.com.archstudio.simulation.domain.model.SimulationResult;
import br.com.archstudio.simulation.domain.model.SimulationResult.Event;
import br.com.archstudio.simulation.domain.model.SimulationResult.Frame;
import br.com.archstudio.simulation.domain.service.SimulationEngine;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Not transactional as a whole: a run must not hold a database connection while it streams frames. */
@Service
class SimulationService implements SimulateArchitecture {

    private static final int MAX_SCENARIOS = 50;

    private final SimulationRepository repository;
    private final ArchitectureSource source;
    private final ApplicationEventPublisher publisher;
    private final MeterRegistry metrics;
    private final Clock clock;
    private final int historyLimit;
    private final Map<UUID, AtomicBoolean> running = new ConcurrentHashMap<>();

    SimulationService(SimulationRepository repository, ArchitectureSource source,
                      ApplicationEventPublisher publisher, MeterRegistry metrics, Clock clock,
                      ArchStudioProperties properties) {
        this.repository = repository;
        this.source = source;
        this.publisher = publisher;
        this.metrics = metrics;
        this.clock = clock;
        this.historyLimit = properties.limits().maxHistoryPerProject();
    }

    @EventListener(ContextRefreshedEvent.class)
    void markInterrupted() {
        repository.failRunning();
    }

    @Override
    public SimulationExecution run(RunSimulation c, Consumer<SimulationExecution> onStart, SimulationEngine.Observer observer) {
        var snapshot = source.capture(c.projectId(), c.versionId());
        SimulationExecution execution = new SimulationExecution(UUID.randomUUID(), c.projectId(), snapshot.id(),
                snapshot.versionId(), snapshot.versionNumber(), c.scenarioId(), c.name(), Status.RUNNING, c.config(),
                null, null, null, clock.instant());
        AtomicBoolean cancelled = new AtomicBoolean();
        repository.insert(execution);
        running.put(execution.id(), cancelled);
        long start = System.nanoTime();
        try {
            onStart.accept(execution);
            SimulationResult result = SimulationEngine.run(snapshot.model(), c.config(), new SimulationEngine.Observer() {
                @Override
                public void frame(Frame frame, List<Event> newEvents) {
                    observer.frame(frame, newEvents);
                }

                @Override
                public boolean cancelled() {
                    return cancelled.get() || observer.cancelled();
                }
            });
            long elapsed = System.nanoTime() - start;
            metrics.timer("archstudio.simulation").record(elapsed, TimeUnit.NANOSECONDS);
            SimulationExecution done = execution.finished(Status.COMPLETED, result.summary(), result.frames(),
                    TimeUnit.NANOSECONDS.toMillis(elapsed));
            repository.finish(done, result.events());
            repository.prune(c.projectId(), historyLimit);
            publisher.publishEvent(new SimulationCompleted(done, result.events()));
            return done;
        } catch (CancellationException e) {
            finishWithoutResult(execution, Status.CANCELLED, start);
            throw e;
        } catch (RuntimeException e) {
            finishWithoutResult(execution, Status.FAILED, start);
            throw e;
        } finally {
            running.remove(execution.id());
        }
    }

    private void finishWithoutResult(SimulationExecution execution, Status status, long start) {
        repository.finish(execution.finished(status, null, null,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)), List.of());
    }

    @Override
    public void cancel(UUID projectId, UUID executionId) {
        get(projectId, executionId);
        AtomicBoolean flag = running.get(executionId);
        if (flag == null) {
            throw DomainException.conflict("simulation-not-running", "The simulation has already finished");
        }
        flag.set(true);
    }

    @Override
    public List<SimulationExecution> history(UUID projectId, int limit) {
        return repository.findByProject(projectId, Math.min(limit, historyLimit));
    }

    @Override
    public SimulationExecution get(UUID projectId, UUID executionId) {
        return repository.find(projectId, executionId)
                .orElseThrow(() -> DomainException.notFound("Simulation", executionId));
    }

    @Override
    public List<Event> events(UUID projectId, UUID executionId) {
        get(projectId, executionId);
        return repository.events(executionId);
    }

    @Override
    public void delete(UUID projectId, UUID executionId) {
        if (!repository.delete(projectId, executionId)) {
            throw DomainException.notFound("Simulation", executionId);
        }
    }

    @Override
    public List<Scenario> scenarios(UUID projectId) {
        return repository.scenarios(projectId);
    }

    @Override
    public Scenario saveScenario(UUID projectId, UUID scenarioId, String name, SimulationConfig config, long revision) {
        if (scenarioId == null && repository.scenarios(projectId).size() >= MAX_SCENARIOS) {
            throw DomainException.limit("too-many-scenarios", "Delete an old scenario before saving another one");
        }
        return repository.save(new Scenario(scenarioId, projectId, name.strip(), config, null, revision), clock.instant());
    }

    @Override
    public void deleteScenario(UUID projectId, UUID scenarioId) {
        if (!repository.deleteScenario(projectId, scenarioId)) {
            throw DomainException.notFound("Scenario", scenarioId);
        }
    }
}
