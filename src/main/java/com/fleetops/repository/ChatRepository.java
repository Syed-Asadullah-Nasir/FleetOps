package com.fleetops.repository;

import com.fleetops.domain.model.ChatMessage;
import java.util.List;

/** Storage of chat messages (FR-52). */
public interface ChatRepository extends Repository<ChatMessage, Integer> {

    /** Returns the conversation about a vessel. */
    List<ChatMessage> findByVessel(int vesselId);

    /** Returns the messages saved after a given one, for the change poller (FR-43, NFR-02). */
    List<ChatMessage> findAfter(int messageId);
}
