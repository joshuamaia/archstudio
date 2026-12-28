package br.com.archstudio.project.infrastructure.adapter.out.persistence;

import br.com.archstudio.project.domain.model.Project;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper
interface ProjectEntityMapper {

    // Domain method that MapStruct mistakes for a fluent setter.
    @Mapping(target = "favorited", ignore = true)
    Project toDomain(ProjectEntity entity);

    @Mapping(target = "revision", ignore = true)
    ProjectEntity toEntity(Project project);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "currentVersion", ignore = true)
    @Mapping(target = "revision", ignore = true)
    void update(Project project, @MappingTarget ProjectEntity entity);
}
