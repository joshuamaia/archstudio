package br.com.archstudio.analysis.application.usecase;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture;
import br.com.archstudio.analysis.application.port.in.ConfigureRules;
import br.com.archstudio.analysis.application.port.out.AnalysisRepository;
import br.com.archstudio.analysis.domain.model.AnalysisExecution;
import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.model.RuleConfiguration;
import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.analysis.domain.rule.ArchitectureRule;
import br.com.archstudio.analysis.domain.service.AnalysisEngine;
import br.com.archstudio.shared.application.port.ArchitectureSource;
import br.com.archstudio.shared.application.port.ArchitectureSource.ArchitectureSnapshot;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Transactional
class AnalysisService implements AnalyseArchitecture, ConfigureRules {

    private static final AnalysisEngine.Progress SILENT = (rule, completed, total) -> { };

    private final AnalysisEngine engine;
    private final AnalysisRepository repository;
    private final ArchitectureSource source;
    private final ApplicationEventPublisher events;
    private final MeterRegistry metrics;
    private final Clock clock;
    private final int historyLimit;

    AnalysisService(AnalysisEngine engine, AnalysisRepository repository, ArchitectureSource source,
                    ApplicationEventPublisher events, MeterRegistry metrics, Clock clock, ArchStudioProperties properties) {
        this.engine = engine;
        this.repository = repository;
        this.source = source;
        this.events = events;
        this.metrics = metrics;
        this.clock = clock;
        this.historyLimit = properties.limits().maxHistoryPerProject();
    }

    @Override
    public AnalysisExecution run(UUID projectId, UUID versionId, AnalysisEngine.Progress progress) {
        ArchitectureSnapshot snapshot = source.capture(projectId, versionId);
        if (snapshot.model().hasNoComponents()) {
            throw DomainException.invalid("empty-architecture", "Add components before running an analysis");
        }
        long start = System.nanoTime();
        AnalysisReport report = engine.analyse(snapshot.model(), repository.configurations(), progress);
        long elapsed = System.nanoTime() - start;
        metrics.timer("archstudio.analysis").record(elapsed, TimeUnit.NANOSECONDS);

        AnalysisExecution execution = new AnalysisExecution(UUID.randomUUID(), projectId, snapshot.id(),
                snapshot.versionId(), snapshot.versionNumber(), TimeUnit.NANOSECONDS.toMillis(elapsed), report, clock.instant());
        repository.insert(execution);
        events.publishEvent(new AnalysisCompleted(execution));
        repository.prune(projectId, historyLimit);
        return execution;
    }

    @Override
    @Transactional(readOnly = true)
    public AnalysisReport evaluate(ArchitectureModel model) {
        return engine.analyse(model, repository.configurations(), SILENT);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AnalysisExecution> history(UUID projectId, int limit) {
        return repository.findByProject(projectId, Math.min(limit, historyLimit));
    }

    @Override
    @Transactional(readOnly = true)
    public AnalysisExecution get(UUID projectId, UUID executionId) {
        return repository.find(projectId, executionId)
                .orElseThrow(() -> DomainException.notFound("Analysis", executionId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AnalysisExecution> latest(UUID projectId) {
        return repository.findByProject(projectId, 1).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConfiguredRule> rules() {
        Map<String, RuleConfiguration> stored = repository.configurations();
        return engine.rules().stream()
                .map(r -> new ConfiguredRule(r, stored.getOrDefault(r.id(), RuleConfiguration.defaults(r.id())))).toList();
    }

    @Override
    public ConfiguredRule configure(String ruleId, boolean enabled, Severity severityOverride,
                                    Map<String, Double> parameters, long revision) {
        ArchitectureRule rule = engine.rules().stream().filter(r -> r.id().equals(ruleId)).findFirst()
                .orElseThrow(() -> DomainException.notFound("Rule", ruleId));
        Map<String, Double> values = parameters == null ? Map.of() : parameters;
        values.forEach((key, value) -> {
            if (!rule.parameters().containsKey(key) || value == null || !Double.isFinite(value) || value < 0) {
                throw DomainException.invalid("invalid-rule-parameter", "Invalid parameter for rule %s: %s".formatted(ruleId, key));
            }
        });
        return new ConfiguredRule(rule, repository.save(
                new RuleConfiguration(ruleId, enabled, severityOverride, values, revision), clock.instant()));
    }
}
