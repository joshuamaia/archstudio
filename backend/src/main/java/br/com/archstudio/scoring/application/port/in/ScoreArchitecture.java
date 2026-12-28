package br.com.archstudio.scoring.application.port.in;

import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.scoring.domain.model.ArchitectureScore;
import br.com.archstudio.scoring.domain.model.ScoreWeights;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ScoreArchitecture {

    ArchitectureScore score(AnalysisReport report);

    /** Most recent first. */
    List<StoredScore> history(UUID projectId, int limit);

    ScoreWeights weights();

    ScoreWeights changeWeights(ScoreWeights weights);

    record StoredScore(UUID id, UUID executionId, Integer versionNumber, Instant createdAt, ArchitectureScore score) {
    }
}
