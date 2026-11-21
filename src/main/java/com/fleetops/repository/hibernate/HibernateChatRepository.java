package com.fleetops.repository.hibernate;

import com.fleetops.domain.model.ChatMessage;
import com.fleetops.repository.ChatRepository;
import java.util.List;
import org.hibernate.SessionFactory;

/**
 * Hibernate implementation of {@link ChatRepository}.
 */
public class HibernateChatRepository extends HibernateRepository<ChatMessage, Integer> implements ChatRepository {

    /**
     * Creates the repository.
     *
     * @param sessionFactory the session factory
     */
    public HibernateChatRepository(SessionFactory sessionFactory) {
        super(sessionFactory, ChatMessage.class);
    }

    @Override
    public List<ChatMessage> findByVessel(int vesselId) {
        return list("from ChatMessage m where m.vessel.vesselId = :vesselId order by m.sentAt asc, m.messageId asc",
                "vesselId", vesselId);
    }

    @Override
    public List<ChatMessage> findAfter(int messageId) {
        return list("from ChatMessage m where m.messageId > :messageId order by m.messageId asc", "messageId", messageId);
    }
}
