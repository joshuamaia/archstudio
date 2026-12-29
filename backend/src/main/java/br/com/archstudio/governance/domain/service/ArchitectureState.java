package br.com.archstudio.governance.domain.service;

import br.com.archstudio.resilience.domain.model.DependencyReport;
import br.com.archstudio.resilience.domain.model.ResilienceIndicators;
import br.com.archstudio.resilience.domain.service.DependencyAnalyzer;
import br.com.archstudio.resilience.domain.service.ResilienceScorer;
import br.com.archstudio.shared.domain.model.ArchitectureModel;

/** A model with the results that several rules need, computed once. {@code versionNumber} is null for the working copy. */
public record ArchitectureState(ArchitectureModel model, Integer versionNumber, DependencyReport dependencies,
                                ResilienceIndicators indicators) {

    public static ArchitectureState of(ArchitectureModel model, Integer versionNumber) {
        DependencyReport dependencies = DependencyAnalyzer.analyse(model);
        return new ArchitectureState(model, versionNumber, dependencies, ResilienceScorer.score(model, dependencies));
    }

    double indicator(String name) {
        return switch (name) {
            case "dependencyRisk" -> indicators.dependencyRisk();
            case "blastRadius" -> indicators.blastRadius();
            case "faultTolerance" -> indicators.faultTolerance();
            case "redundancy" -> indicators.redundancy();
            case "recoveryReadiness" -> indicators.recoveryReadiness();
            case "cascadingRisk" -> indicators.cascadingRisk();
            default -> indicators.resilience();
        };
    }
}
