package br.com.archstudio.designer.infrastructure.adapter.out.persistence;

import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Protocol;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class DesignerEntities {

    private DesignerEntities() {
    }

    @Entity(name = "ArchitectureWorkspace")
    @Table(name = "architecture_workspace")
    static class WorkspaceEntity {
        @Id
        public UUID projectId;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<ComponentGroup> groups;
        public Instant updatedAt;
        @Version
        @Column(name = "lock_version")
        public Long revision;
    }

    @Entity(name = "ArchitectureComponent")
    @Table(name = "architecture_component")
    static class ComponentEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public String type;
        @Enumerated(EnumType.STRING)
        public ComponentCategory category;
        public String name;
        @Column(columnDefinition = "text")
        public String description;
        public double x;
        public double y;
        public UUID groupId;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, Object> properties;
        public int position;
    }

    @Entity(name = "ArchitectureConnection")
    @Table(name = "architecture_connection")
    static class ConnectionEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public UUID sourceId;
        public UUID targetId;
        @Enumerated(EnumType.STRING)
        public Protocol protocol;
        public boolean async;
        public String label;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, Object> properties;
        public int position;
    }

    @Mapper
    interface DesignerMapper {
        ComponentNode toDomain(ComponentEntity entity);

        ConnectionEdge toDomain(ConnectionEntity entity);

        @Mapping(target = "projectId", ignore = true)
        @Mapping(target = "position", ignore = true)
        void update(ComponentNode component, @MappingTarget ComponentEntity entity);

        @Mapping(target = "projectId", ignore = true)
        @Mapping(target = "position", ignore = true)
        void update(ConnectionEdge connection, @MappingTarget ConnectionEntity entity);
    }
}
