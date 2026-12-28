package br.com.archstudio.advisor.infrastructure.adapter.out.persistence;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Conversation;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Message;
import br.com.archstudio.advisor.application.port.out.ConversationRepository;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional
class ConversationPersistenceAdapter implements ConversationRepository {

    @Entity(name = "AdvisorConversation")
    @Table(name = "advisor_conversation")
    static class ConversationEntity {
        @Id
        public UUID id;
        public UUID projectId;
        public String title;
        public Instant createdAt;
        public Instant updatedAt;
    }

    @Entity(name = "AdvisorMessage")
    @Table(name = "advisor_message")
    static class MessageEntity {
        @Id
        public UUID id;
        public UUID conversationId;
        public String role;
        @Column(columnDefinition = "text")
        public String content;
        public boolean saved;
        public boolean complete;
        public String model;
        public Integer promptTokens;
        public Integer completionTokens;
        public Long durationMs;
        public Instant createdAt;
    }

    @Mapper
    interface ConversationMapper {
        Conversation toDomain(ConversationEntity entity);

        @Mapping(target = "user", expression = "java(\"USER\".equals(entity.role))")
        Message toDomain(MessageEntity entity);

        @Mapping(target = "role", expression = "java(message.user() ? \"USER\" : \"ASSISTANT\")")
        MessageEntity toEntity(Message message);
    }

    private final EntityManager em;
    private final ConversationMapper mapper;

    ConversationPersistenceAdapter(EntityManager em, ConversationMapper mapper) {
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public Conversation create(UUID projectId, String title, Instant now, int keep) {
        ConversationEntity entity = new ConversationEntity();
        entity.id = UUID.randomUUID();
        entity.projectId = projectId;
        entity.title = title;
        entity.createdAt = now;
        entity.updatedAt = now;
        em.persist(entity);
        em.flush();
        // Conversations with saved recommendations are never discarded automatically.
        em.createNativeQuery("""
                delete from advisor_conversation where id in (
                    select c.id from advisor_conversation c where c.project_id = :project and not exists (
                        select 1 from advisor_message m where m.conversation_id = c.id and m.saved)
                    order by c.updated_at desc offset :keep)""")
                .setParameter("project", projectId).setParameter("keep", keep).executeUpdate();
        return mapper.toDomain(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Conversation> find(UUID projectId, UUID id) {
        return Optional.ofNullable(em.find(ConversationEntity.class, id)).filter(e -> e.projectId.equals(projectId))
                .map(mapper::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Conversation> findByProject(UUID projectId) {
        return em.createQuery("from AdvisorConversation where projectId = :id order by updatedAt desc", ConversationEntity.class)
                .setParameter("id", projectId).setMaxResults(50).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public boolean delete(UUID projectId, UUID id) {
        return em.createQuery("delete from AdvisorConversation where id = :id and projectId = :project")
                .setParameter("id", id).setParameter("project", projectId).executeUpdate() > 0;
    }

    @Override
    public void append(Message message) {
        em.persist(mapper.toEntity(message));
        em.createQuery("update AdvisorConversation set updatedAt = :now where id = :id")
                .setParameter("now", message.createdAt()).setParameter("id", message.conversationId()).executeUpdate();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> messages(UUID conversationId) {
        return em.createQuery("from AdvisorMessage where conversationId = :id order by createdAt, role desc", MessageEntity.class)
                .setParameter("id", conversationId).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> saved(UUID projectId) {
        return em.createQuery("""
                select m from AdvisorMessage m join AdvisorConversation c on c.id = m.conversationId
                where c.projectId = :id and m.saved order by m.createdAt desc""", MessageEntity.class)
                .setParameter("id", projectId).setMaxResults(100).getResultList().stream().map(mapper::toDomain).toList();
    }

    @Override
    public Optional<Message> setSaved(UUID projectId, UUID messageId, boolean saved) {
        return Optional.ofNullable(em.find(MessageEntity.class, messageId))
                .filter(m -> find(projectId, m.conversationId).isPresent()).map(m -> {
                    m.saved = saved;
                    return mapper.toDomain(m);
                });
    }
}
