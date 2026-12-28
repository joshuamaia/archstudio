package br.com.archstudio.versioning.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Published, immutable version. Its content lives in a snapshot. */
public record ArchitectureVersion(UUID id, UUID projectId, int number, String name, String description, UUID snapshotId,
                                  Integer restoredFrom, int componentCount, Instant createdAt) {
}
