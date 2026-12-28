package br.com.archstudio.analysis.domain.model;

import java.util.List;
import java.util.UUID;

/** Structural measurements of the graph, computed once per analysis. */
public record GraphMetrics(int components, int connections, int synchronousConnections, int entryPoints, int cycles,
                           boolean acyclic, int weakComponents, List<UUID> articulationPoints, List<UUID> criticalPath,
                           double criticalPathLatencyMs, boolean criticalPathLatencyComplete, int longestSyncChain,
                           double averageDegree, double density) {
}
