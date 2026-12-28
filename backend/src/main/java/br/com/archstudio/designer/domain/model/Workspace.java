package br.com.archstudio.designer.domain.model;

import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.time.Instant;
import java.util.UUID;

/** Editable architecture of a project. {@code revision} grows on every save and guards concurrent edits. */
public record Workspace(UUID projectId, long revision, Instant updatedAt, ArchitectureModel model) {
}
