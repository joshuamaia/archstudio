package br.com.archstudio.project.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Project(UUID id, String name, String description, String category, List<String> tags, String requirements,
                      ProjectStatus status, boolean favorite, int currentVersion, String templateId, Instant createdAt,
                      Instant updatedAt, long revision) {

    public Project {
        if (name == null || name.isBlank()) {
            throw DomainException.invalid("project-name-required", "The project name is required");
        }
        name = name.strip();
        description = description == null ? "" : description;
        requirements = requirements == null ? "" : requirements;
        tags = tags == null ? List.of() : tags.stream().map(String::strip).filter(t -> !t.isEmpty()).distinct().toList();
    }

    public static Project create(String name, String description, String category, List<String> tags,
                                 String requirements, String templateId, Instant now) {
        return new Project(UUID.randomUUID(), name, description, category, tags, requirements, ProjectStatus.DRAFT, false,
                0, templateId, now, now, 0);
    }

    public Project edit(String newName, String newDescription, String newCategory, List<String> newTags,
                        String newRequirements, ProjectStatus newStatus, long expectedRevision, Instant now) {
        return new Project(id, newName, newDescription, newCategory, newTags, newRequirements, newStatus, favorite,
                currentVersion, templateId, createdAt, now, expectedRevision);
    }

    /** Stable fingerprint used to notice that the requirements changed after a decision. */
    public String requirementsHash() {
        return UUID.nameUUIDFromBytes(requirements.strip().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    public Project duplicate(String newName, Instant now) {
        return create(newName, description, category, tags, requirements, templateId, now);
    }

    public Project favorited(boolean value) {
        return new Project(id, name, description, category, tags, requirements, status, value, currentVersion, templateId,
                createdAt, updatedAt, revision);
    }

    public Project inStatus(ProjectStatus value, Instant now) {
        return new Project(id, name, description, category, tags, requirements, value, favorite, currentVersion,
                templateId, createdAt, now, revision);
    }
}
