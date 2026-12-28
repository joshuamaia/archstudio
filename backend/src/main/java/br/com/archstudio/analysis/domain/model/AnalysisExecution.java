package br.com.archstudio.analysis.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Stored analysis, always linked to the snapshot it examined. */
public record AnalysisExecution(UUID id, UUID projectId, UUID snapshotId, UUID versionId, Integer versionNumber,
                                long durationMs, AnalysisReport report, Instant createdAt) {
}
