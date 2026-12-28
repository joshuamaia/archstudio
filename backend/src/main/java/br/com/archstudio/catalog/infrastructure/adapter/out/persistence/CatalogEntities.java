package br.com.archstudio.catalog.infrastructure.adapter.out.persistence;

import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.shared.domain.model.ComponentCategory;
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

final class CatalogEntities {

    private CatalogEntities() {
    }

    @Entity(name = "ComponentTemplate")
    @Table(name = "component_template")
    static class ComponentTemplateEntity {
        @Id
        public String type;
        @Enumerated(EnumType.STRING)
        public ComponentCategory category;
        public String name;
        public String icon;
        public String descriptionEn;
        public String descriptionPt;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, Object> defaultProperties;
        @JdbcTypeCode(SqlTypes.JSON)
        public List<String> propertyKeys;
        public boolean custom;
        public int position;
        public Instant createdAt;
        public Instant updatedAt;
        @Version
        @Column(name = "lock_version")
        public Long revision;
    }

    @Entity(name = "ArchitectureTemplate")
    @Table(name = "architecture_template")
    static class ArchitectureTemplateEntity {
        @Id
        public String id;
        public int position;
        public boolean antipattern;
        @JdbcTypeCode(SqlTypes.JSON)
        public ArchitectureTemplate content;
        public Instant updatedAt;
    }

    @Mapper
    interface CatalogMapper {
        ComponentTemplate toDomain(ComponentTemplateEntity entity);

        @Mapping(target = "createdAt", ignore = true)
        @Mapping(target = "updatedAt", ignore = true)
        @Mapping(target = "revision", ignore = true)
        void update(ComponentTemplate template, @MappingTarget ComponentTemplateEntity entity);
    }
}
