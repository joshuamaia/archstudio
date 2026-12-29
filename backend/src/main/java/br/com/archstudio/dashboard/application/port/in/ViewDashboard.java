package br.com.archstudio.dashboard.application.port.in;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read model that aggregates every module. It never changes data. */
public interface ViewDashboard {

    Dashboard view();

    /** @param averageScore mean of the latest score of each project; null when nothing was analysed */
    record Dashboard(long projects, long architectures, long versions, long components, long analyses, long simulations,
                     Double averageScore, long criticalRisks, List<ProjectCard> recent, List<ProjectCard> favorites,
                     List<SimulationCard> latestSimulations, List<EvolutionPoint> evolution,
                     Governance governance) {
    }

    /**
     * Latest assessment of each project that is not archived.
     *
     * @param governance mean of the projects that have something to govern; null when there is none
     */
    record Governance(int projects, Double resilience, Double governance, Double drift, long openAlerts, long pendingReviews,
                      List<AttentionCard> attention) {
    }

    record AttentionCard(UUID projectId, String name, Double resilience, Double governance, double drift, int openAlerts,
                         int pendingReviews) {
    }

    record ProjectCard(UUID id, String name, String category, String status, boolean favorite, int currentVersion,
                       int components, Double score, Instant updatedAt) {
    }

    record SimulationCard(UUID id, UUID projectId, String projectName, String name, String status, Double availability,
                          Instant createdAt) {
    }

    record EvolutionPoint(LocalDate day, double averageScore, int analyses) {
    }
}
