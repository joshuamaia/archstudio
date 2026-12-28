package br.com.archstudio.catalog.infrastructure.adapter.out.persistence;

import br.com.archstudio.catalog.application.port.out.CatalogRepository;
import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.infrastructure.adapter.out.persistence.CatalogEntities.ArchitectureTemplateEntity;
import br.com.archstudio.catalog.infrastructure.adapter.out.persistence.CatalogEntities.CatalogMapper;
import br.com.archstudio.catalog.infrastructure.adapter.out.persistence.CatalogEntities.ComponentTemplateEntity;
import br.com.archstudio.shared.domain.exception.DomainException;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
class CatalogPersistenceAdapter implements CatalogRepository {

    private final EntityManager em;
    private final CatalogMapper mapper;

    CatalogPersistenceAdapter(EntityManager em, CatalogMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public List<ComponentTemplate> components() {
        return em.createQuery("from ComponentTemplate order by position, name", ComponentTemplateEntity.class)
                .getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<ComponentTemplate> component(String type) {
        return Optional.ofNullable(em.find(ComponentTemplateEntity.class, type)).map(mapper::toDomain);
    }

    @Override
    public ComponentTemplate save(ComponentTemplate template, Instant now) {
        ComponentTemplateEntity entity = em.find(ComponentTemplateEntity.class, template.type());
        if (entity == null) {
            entity = new ComponentTemplateEntity();
            mapper.update(template, entity);
            entity.createdAt = now;
            entity.updatedAt = now;
            em.persist(entity);
        } else {
            if (template.custom() && entity.revision != template.revision()) {
                throw DomainException.conflict("stale-revision", "The component was changed by another operation");
            }
            if (!mapper.toDomain(entity).equals(new ComponentTemplate(template.type(), template.category(),
                    template.name(), template.icon(), template.descriptionEn(), template.descriptionPt(),
                    template.defaultProperties(), template.propertyKeys(), template.custom(), template.position(),
                    entity.revision))) {
                mapper.update(template, entity);
                entity.updatedAt = now;
            }
        }
        em.flush();
        return mapper.toDomain(entity);
    }

    @Override
    public void deleteComponent(String type) {
        em.createQuery("delete from ComponentTemplate where type = :type").setParameter("type", type).executeUpdate();
    }

    @Override
    public boolean isInUse(String type) {
        return (boolean) em.createNativeQuery(
                "select exists(select 1 from architecture_component where type = :type)", Boolean.class)
                .setParameter("type", type).getSingleResult();
    }

    @Override
    public List<ArchitectureTemplate> templates() {
        return em.createQuery("from ArchitectureTemplate order by position", ArchitectureTemplateEntity.class)
                .getResultList().stream().map(e -> e.content).toList();
    }

    @Override
    public Optional<ArchitectureTemplate> template(String id) {
        return Optional.ofNullable(em.find(ArchitectureTemplateEntity.class, id)).map(e -> e.content);
    }

    @Override
    public void save(ArchitectureTemplate template, Instant now) {
        ArchitectureTemplateEntity entity = new ArchitectureTemplateEntity();
        entity.id = template.id();
        entity.position = template.position();
        entity.antipattern = template.antipattern();
        entity.content = template;
        entity.updatedAt = now;
        em.merge(entity);
    }
}
