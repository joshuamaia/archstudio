package br.com.archstudio.governance.application.usecase;

import br.com.archstudio.decision.application.port.in.ManageDecisions.DecisionChanged;
import br.com.archstudio.designer.application.port.in.DesignArchitecture.ArchitectureSaved;
import br.com.archstudio.governance.application.port.in.GovernDecisions;
import br.com.archstudio.governance.application.port.out.GovernanceRepository;
import br.com.archstudio.governance.domain.model.ReviewAlert.Source;
import br.com.archstudio.project.application.port.in.ManageProjects.ProjectEdited;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.simulation.application.port.in.SimulateArchitecture.SimulationCompleted;
import br.com.archstudio.versioning.application.port.in.ManageVersions.VersionPublished;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs the evaluations after the change was committed, one at a time and outside the request, so that governance never
 * delays or breaks a save. Changes that arrive together are evaluated once.
 */
@Component
class GovernanceObserver {

    private static final Logger LOG = LoggerFactory.getLogger(GovernanceObserver.class);
    private static final long DELAY_MS = 400;

    private final GovernDecisions governance;
    private final GovernanceRepository repository;
    private final Clock clock;
    private final Map<UUID, Source> waiting = new ConcurrentHashMap<>();
    private final Set<UUID> scheduled = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService worker =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("governance").factory());

    GovernanceObserver(GovernDecisions governance, GovernanceRepository repository, Clock clock) {
        this.governance = governance;
        this.repository = repository;
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(ArchitectureSaved event) {
        enqueue(event.projectId(), Source.SAVE);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(VersionPublished event) {
        enqueue(event.version().projectId(), Source.PUBLISH);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(DecisionChanged event) {
        enqueue(event.projectId(), Source.SAVE);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(ProjectEdited event) {
        enqueue(event.projectId(), Source.SAVE);
    }

    /** In the same thread: the person who ran the simulation sees the evidence as soon as it ends. */
    @EventListener
    void on(SimulationCompleted event) {
        guarded(event.execution().projectId(), () -> governance.judge(event));
    }

    /** Assumptions and reviews expire without anybody touching the project. */
    @Scheduled(initialDelay = 1, fixedDelay = 360, timeUnit = TimeUnit.MINUTES)
    void checkDates() {
        repository.projectsWithDates(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)).forEach(id -> enqueue(id, Source.SCHEDULE));
    }

    private void enqueue(UUID projectId, Source source) {
        waiting.merge(projectId, source, (a, b) -> a == Source.PUBLISH ? a : b);
        if (scheduled.add(projectId)) {
            worker.schedule(() -> {
                scheduled.remove(projectId);
                Source latest = waiting.remove(projectId);
                guarded(projectId, () -> governance.evaluate(projectId, latest == null ? source : latest));
            }, DELAY_MS, TimeUnit.MILLISECONDS);
        }
    }

    private static void guarded(UUID projectId, Runnable work) {
        try {
            work.run();
        } catch (DomainException e) {
            LOG.debug("Governance evaluation of {} skipped: {}", projectId, e.getMessage()); // The project was deleted meanwhile.
        } catch (RuntimeException e) {
            LOG.atWarn().addKeyValue("project", projectId).setCause(e).log("Governance evaluation failed");
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
