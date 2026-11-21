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

    /**
     * Returns the messages saved after a given one, for the change poller (FR-43, NFR-02).
     *
     * @param messageId the id of the last message already seen; 0 returns every message
     * @return the newer messages of all vessels, in the order they were saved, possibly empty
     */
    List<ChatMessage> findAfter(int messageId);
}
