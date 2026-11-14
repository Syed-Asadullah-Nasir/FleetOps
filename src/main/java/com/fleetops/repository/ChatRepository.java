package com.fleetops.repository;

import com.fleetops.domain.model.ChatMessage;
import java.util.List;

/**
 * Storage of chat messages (FR-52).
 */
public interface ChatRepository extends Repository<ChatMessage, Integer> {

    /**
     * Returns the conversation about a vessel.
     *
     * @param vesselId the vessel id
     * @return the messages, oldest first, possibly empty
     */
    List<ChatMessage> findByVessel(int vesselId);
}
