package br.com.archstudio.project.application.port.out;

import br.com.archstudio.project.application.port.in.ManageProjects.ProjectSearch;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.shared.application.PageResult;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ProjectRepository {

    Project insert(Project project);

    /** Fails with a conflict when {@code project.revision()} is not the stored one. */
    Project update(Project project);

    Optional<Project> find(UUID id);

    PageResult<Project> search(ProjectSearch search);

    void delete(UUID id);

    void touch(UUID id, Instant now);

    int incrementVersion(UUID id, Instant now);
}
