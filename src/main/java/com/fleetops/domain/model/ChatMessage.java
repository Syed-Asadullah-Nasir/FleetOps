package com.fleetops.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * A chat message between a dispatcher and a vessel operator (FR-52).
 */
@Entity
@Table(name = "chat_messages")
public class ChatMessage implements Serializable {

    /** Fixed version id so that incompatible serialized data is detected (NFR-24). */
    @Serial
    private static final long serialVersionUID = 1L;

    /** The id (0 until the message is saved). */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "message_id")
    private int messageId;

    /** The message text. */
    @Column(name = "body", nullable = false)
    private String body;

    /** When the message was sent. */
    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    /** The vessel the conversation is about. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "vessel_id", nullable = false)
    private Vessel vessel;

    /** The sender. */
    @ManyToOne(optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    /** The assistance request the message is about, or null. */
    @ManyToOne
    @JoinColumn(name = "request_id")
    private AssistanceRequest assistanceRequest;

    /** The incident the message is about, or null. */
    @ManyToOne
    @JoinColumn(name = "incident_id")
    private Incident incident;

    /**
     * Creates an empty ChatMessage. Needed by Hibernate; use the other constructor in code.
     */
    public ChatMessage() {
    }

    /**
     * Creates a message sent now.
     *
     * @param vessel the vessel
     * @param sender the sender
     * @param body the message text
     */
    public ChatMessage(Vessel vessel, User sender, String body) {
        this.vessel = vessel;
        this.sender = sender;
        this.body = body;
        this.sentAt = LocalDateTime.now();
    }

    /**
     * Returns the id (0 until the message is saved).
     *
     * @return the id (0 until the message is saved)
     */
    public int getMessageId() {
        return messageId;
    }

    /**
     * Sets the id (0 until the message is saved).
     *
     * @param messageId the id (0 until the message is saved)
     */
    public void setMessageId(int messageId) {
        this.messageId = messageId;
    }

    /**
     * Returns the message text.
     *
     * @return the message text
     */
    public String getBody() {
        return body;
    }

    /**
     * Sets the message text.
     *
     * @param body the message text
     */
    public void setBody(String body) {
        this.body = body;
    }

    /**
     * Returns when the message was sent.
     *
     * @return when the message was sent
     */
    public LocalDateTime getSentAt() {
        return sentAt;
    }

    /**
     * Sets when the message was sent.
     *
     * @param sentAt when the message was sent
     */
    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    /**
     * Returns the vessel the conversation is about.
     *
     * @return the vessel the conversation is about
     */
    public Vessel getVessel() {
        return vessel;
    }

    /**
     * Sets the vessel the conversation is about.
     *
     * @param vessel the vessel the conversation is about
     */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    /**
     * Returns the sender.
     *
     * @return the sender
     */
    public User getSender() {
        return sender;
    }

    /**
     * Sets the sender.
     *
     * @param sender the sender
     */
    public void setSender(User sender) {
        this.sender = sender;
    }

    /**
     * Returns the assistance request the message is about, or null.
     *
     * @return the assistance request the message is about, or null
     */
    public AssistanceRequest getAssistanceRequest() {
        return assistanceRequest;
    }

    /**
     * Sets the assistance request the message is about, or null.
     *
     * @param assistanceRequest the assistance request the message is about, or null
     */
    public void setAssistanceRequest(AssistanceRequest assistanceRequest) {
        this.assistanceRequest = assistanceRequest;
    }

    /**
     * Returns the incident the message is about, or null.
     *
     * @return the incident the message is about, or null
     */
    public Incident getIncident() {
        return incident;
    }

    /**
     * Sets the incident the message is about, or null.
     *
     * @param incident the incident the message is about, or null
     */
    public void setIncident(Incident incident) {
        this.incident = incident;
    }

    /**
     * Two objects are equal when they have the same saved id. Unsaved objects (id 0) are only equal to themselves.
     *
     * @param o the object to compare with
     * @return {@code true} if both are saved ChatMessage objects with the same id
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ChatMessage other)) {
            return false;
        }
        return messageId != 0 && messageId == other.getMessageId();
    }

    /**
     * Returns a hash code that stays the same when the id is assigned on save.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return ChatMessage.class.getSimpleName().hashCode();
    }
}
