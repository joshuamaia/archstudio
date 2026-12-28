package br.com.archstudio.scoring.application.usecase;

import br.com.archstudio.analysis.application.port.in.AnalyseArchitecture.AnalysisCompleted;
import br.com.archstudio.analysis.application.port.in.ConfigureRules;
import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.scoring.application.port.in.ScoreArchitecture;
import br.com.archstudio.scoring.application.port.out.ScoreRepository;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.scoring.domain.model.ScoreWeights;
import br.com.archstudio.scoring.domain.service.ScoreCalculator;
import br.com.archstudio.shared.application.port.SettingsStore;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
class ScoringService implements ScoreArchitecture {

    private static final String WEIGHTS = "score-weights";

    private final ScoreRepository repository;
    private final ConfigureRules rules;
    private final SettingsStore settings;

    ScoringService(ScoreRepository repository, ConfigureRules rules, SettingsStore settings) {
        this.repository = repository;
        this.rules = rules;
        this.settings = settings;
    }

    @EventListener
    void on(AnalysisCompleted event) {
        var execution = event.execution();
        repository.insert(execution.projectId(), new StoredScore(UUID.randomUUID(), execution.id(),
                execution.versionNumber(), execution.createdAt(), score(execution.report())));
    }

    @Override
    @Transactional(readOnly = true)
    public ArchitectureScore score(AnalysisReport report) {
        return ScoreCalculator.calculate(report, rules.rules().stream().map(ConfigureRules.ConfiguredRule::rule).toList(),
                weights());
    }

    @Override
    @Transactional(readOnly = true)
    public List<StoredScore> history(UUID projectId, int limit) {
        return repository.findByProject(projectId, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public ScoreWeights weights() {
        return settings.get(WEIGHTS, ScoreWeights.class).orElseGet(ScoreWeights::defaults);
    }

    @Override
    public ScoreWeights changeWeights(ScoreWeights weights) {
        settings.put(WEIGHTS, weights);
        return weights;
    }
}
