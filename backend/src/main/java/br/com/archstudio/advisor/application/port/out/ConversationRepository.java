package br.com.archstudio.advisor.application.port.out;

import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Conversation;
import br.com.archstudio.advisor.application.port.in.AdviseArchitecture.Message;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository {

    Conversation create(UUID projectId, String title, Instant now, int keep);

    Optional<Conversation> find(UUID projectId, UUID id);

    List<Conversation> findByProject(UUID projectId);

    boolean delete(UUID projectId, UUID id);

    void append(Message message);

    List<Message> messages(UUID conversationId);

    List<Message> saved(UUID projectId);

    Optional<Message> setSaved(UUID projectId, UUID messageId, boolean saved);
}
