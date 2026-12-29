package br.com.archstudio.project.application.usecase;

import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.application.port.out.ProjectRepository;
import br.com.archstudio.project.application.port.out.ProjectWorkspace;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.project.domain.model.ProjectStatus;
import br.com.archstudio.shared.application.PageResult;
import br.com.archstudio.shared.domain.exception.DomainException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
@Transactional
class ProjectService implements ManageProjects {

    private final ProjectRepository projects;
    private final ProjectWorkspace workspace;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ProjectService(ProjectRepository projects, ProjectWorkspace workspace, ApplicationEventPublisher events, Clock clock) {
        this.projects = projects;
        this.workspace = workspace;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Project create(CreateProject c) {
        Project project = projects.insert(Project.create(c.name(), c.description(), c.category(), c.tags(),
                c.requirements(), c.templateId(), clock.instant()));
        workspace.initialise(project.id(), c.templateId());
        return project;
    }

    @Override
    @Transactional(readOnly = true)
    public Project get(UUID id) {
        return projects.find(id).orElseThrow(() -> DomainException.notFound("Project", id));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<Project> search(ProjectSearch search) {
        return projects.search(search);
    }

    @Override
    public Project update(UUID id, UpdateProject c) {
        Project edited = projects.update(get(id).edit(c.name(), c.description(), c.category(), c.tags(), c.requirements(),
                c.status(), c.revision(), clock.instant()));
        events.publishEvent(new ProjectEdited(id));
        return edited;
    }

    @Override
    public Project duplicate(UUID id, String name) {
        Project copy = projects.insert(get(id).duplicate(name, clock.instant()));
        workspace.copy(id, copy.id());
        return copy;
    }

    @Override
    public Project setFavorite(UUID id, boolean favorite) {
        return projects.update(get(id).favorited(favorite));
    }

    @Override
    public Project setArchived(UUID id, boolean archived) {
        return projects.update(get(id).inStatus(archived ? ProjectStatus.ARCHIVED : ProjectStatus.ACTIVE,
                clock.instant()));
    }

    @Override
    public void delete(UUID id) {
        get(id);
        projects.delete(id);
    }

    @Override
    public void touch(UUID id) {
        projects.touch(id, clock.instant());
    }

    @Override
    public int advanceVersion(UUID id) {
        return projects.incrementVersion(id, clock.instant());
    }
}
