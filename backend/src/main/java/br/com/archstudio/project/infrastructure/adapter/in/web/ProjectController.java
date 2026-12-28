package br.com.archstudio.project.infrastructure.adapter.in.web;

import br.com.archstudio.project.application.port.in.ManageProjects;
import br.com.archstudio.project.application.port.in.ManageProjects.ProjectSearch;
import br.com.archstudio.project.domain.model.Project;
import br.com.archstudio.project.domain.model.ProjectStatus;
import br.com.archstudio.shared.application.PageResult;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.mapstruct.Mapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Projects")
class ProjectController {

    record ProjectRequest(@NotBlank @Size(max = 120) String name, @Size(max = 4000) String description,
                          @NotBlank @Size(max = 60) String category,
                          @Size(max = 12) List<@NotBlank @Size(max = 30) String> tags,
                          @Size(max = 8000) String requirements, @Size(max = 60) String templateId) {
    }

    record ProjectUpdateRequest(@NotBlank @Size(max = 120) String name, @Size(max = 4000) String description,
                                @NotBlank @Size(max = 60) String category,
                                @Size(max = 12) List<@NotBlank @Size(max = 30) String> tags,
                                @Size(max = 8000) String requirements, @NotNull ProjectStatus status, long revision) {
    }

    record DuplicateRequest(@NotBlank @Size(max = 120) String name) {
    }

    record FlagRequest(boolean value) {
    }

    record ProjectResponse(UUID id, String name, String description, String category, List<String> tags,
                           String requirements, ProjectStatus status, boolean favorite, int currentVersion,
                           String templateId, Instant createdAt, Instant updatedAt, long revision) {
    }

    @Mapper
    interface ProjectWebMapper {
        ProjectResponse toResponse(Project project);

        ManageProjects.CreateProject toCommand(ProjectRequest request);

        ManageProjects.UpdateProject toCommand(ProjectUpdateRequest request);
    }

    private final ManageProjects projects;
    private final ProjectWebMapper mapper;

    ProjectController(ManageProjects projects, ProjectWebMapper mapper) {
        this.projects = projects;
        this.mapper = mapper;
    }

    @GetMapping
    PageResult<ProjectResponse> search(@RequestParam(required = false) @Size(max = 120) String q,
                                       @RequestParam(required = false) ProjectStatus status,
                                       @RequestParam(required = false) String category,
                                       @RequestParam(required = false) String tag,
                                       @RequestParam(required = false) Boolean favorite,
                                       @RequestParam(defaultValue = "updatedAt") String sort,
                                       @RequestParam(defaultValue = "true") boolean desc,
                                       @RequestParam(defaultValue = "0") @Min(0) int page,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return projects.search(new ProjectSearch(q, status, category, tag, favorite, sort, desc, page, size))
                .map(mapper::toResponse);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProjectResponse create(@Valid @RequestBody ProjectRequest request) {
        return mapper.toResponse(projects.create(mapper.toCommand(request)));
    }

    @GetMapping("/{id}")
    ProjectResponse get(@PathVariable UUID id) {
        return mapper.toResponse(projects.get(id));
    }

    @PutMapping("/{id}")
    ProjectResponse update(@PathVariable UUID id, @Valid @RequestBody ProjectUpdateRequest request) {
        return mapper.toResponse(projects.update(id, mapper.toCommand(request)));
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    ProjectResponse duplicate(@PathVariable UUID id, @Valid @RequestBody DuplicateRequest request) {
        return mapper.toResponse(projects.duplicate(id, request.name()));
    }

    @PutMapping("/{id}/favorite")
    ProjectResponse favorite(@PathVariable UUID id, @RequestBody FlagRequest request) {
        return mapper.toResponse(projects.setFavorite(id, request.value()));
    }

    @PutMapping("/{id}/archived")
    ProjectResponse archived(@PathVariable UUID id, @RequestBody FlagRequest request) {
        return mapper.toResponse(projects.setArchived(id, request.value()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        projects.delete(id);
    }
}
