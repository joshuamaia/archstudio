package br.com.archstudio.project.application.port.in;

import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.project.domain.model.ProjectStatus;
import br.com.archstudio.shared.application.PageResult;

import java.util.List;
import java.util.UUID;

public interface ManageProjects {

    Project create(CreateProject command);

    Project get(UUID id);

    PageResult<Project> search(ProjectSearch search);

    Project update(UUID id, UpdateProject command);

    /** Copies the project and its working architecture. Version and analysis history are not copied. */
    Project duplicate(UUID id, String name);

    Project setFavorite(UUID id, boolean favorite);

    Project setArchived(UUID id, boolean archived);

    void delete(UUID id);

    /** Records that the architecture of the project changed. */
    void touch(UUID id);

    /** Reserves and returns the next version number, serialising concurrent publications. */
    int advanceVersion(UUID id);

    /** Published when the description or the requirements of a project are edited (Observer). */
    record ProjectEdited(UUID projectId) {
    }

    record CreateProject(String name, String description, String category, List<String> tags, String requirements,
                         String templateId) {
    }

    record UpdateProject(String name, String description, String category, List<String> tags, String requirements,
                         ProjectStatus status, long revision) {
    }

    record ProjectSearch(String text, ProjectStatus status, String category, String tag, Boolean favorite, String sort,
                         boolean descending, int page, int size) {
    }
}
