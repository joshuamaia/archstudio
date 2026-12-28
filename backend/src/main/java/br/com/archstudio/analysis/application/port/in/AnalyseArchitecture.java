package br.com.archstudio.analysis.application.port.in;

import br.com.archstudio.analysis.domain.model.AnalysisExecution;
import br.com.archstudio.analysis.domain.model.AnalysisReport;
import br.com.archstudio.analysis.domain.service.AnalysisEngine;
import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AnalyseArchitecture {

    /** Analyses the working copy, or a published version, and stores the result. */
    AnalysisExecution run(UUID projectId, UUID versionId, AnalysisEngine.Progress progress);

    /** Analyses a model without storing anything. Used to compare versions. */
    AnalysisReport evaluate(ArchitectureModel model);

    List<AnalysisExecution> history(UUID projectId, int limit);

    AnalysisExecution get(UUID projectId, UUID executionId);

    Optional<AnalysisExecution> latest(UUID projectId);

    /** Published after an analysis is stored, inside the same transaction (Observer). */
    record AnalysisCompleted(AnalysisExecution execution) {
    }
}
