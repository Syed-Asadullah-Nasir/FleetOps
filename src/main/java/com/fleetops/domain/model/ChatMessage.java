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

/** A chat message between a dispatcher and a vessel operator (FR-52). */
@Entity
@Table(name = "chat_messages")
public class ChatMessage implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "message_id")
    private int messageId;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @ManyToOne(optional = false)
    @JoinColumn(name = "vessel_id", nullable = false)
    private Vessel vessel;

    @ManyToOne(optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @ManyToOne
    @JoinColumn(name = "request_id")
    private AssistanceRequest assistanceRequest;

    @ManyToOne
    @JoinColumn(name = "incident_id")
    private Incident incident;

    /** Creates an empty ChatMessage. */
    public ChatMessage() {
    }

    /** Creates a message sent now. */
    public ChatMessage(Vessel vessel, User sender, String body) {
        this.vessel = vessel;
        this.sender = sender;
        this.body = body;
        this.sentAt = LocalDateTime.now();
    }

    /** Returns the id (0 until the message is saved). */
    public int getMessageId() {
        return messageId;
    }

    /** Sets the id (0 until the message is saved). */
    public void setMessageId(int messageId) {
        this.messageId = messageId;
    }

    /** Returns the message text. */
    public String getBody() {
        return body;
    }

    /** Sets the message text. */
    public void setBody(String body) {
        this.body = body;
    }

    /** Returns when the message was sent. */
    public LocalDateTime getSentAt() {
        return sentAt;
    }

    /** Sets when the message was sent. */
    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    /** Returns the vessel the conversation is about. */
    public Vessel getVessel() {
        return vessel;
    }

    /** Sets the vessel the conversation is about. */
    public void setVessel(Vessel vessel) {
        this.vessel = vessel;
    }

    /** Returns the sender. */
    public User getSender() {
        return sender;
    }

    /** Sets the sender. */
    public void setSender(User sender) {
        this.sender = sender;
    }

    /** Returns the assistance request the message is about, or null. */
    public AssistanceRequest getAssistanceRequest() {
        return assistanceRequest;
    }

    /** Sets the assistance request the message is about, or null. */
    public void setAssistanceRequest(AssistanceRequest assistanceRequest) {
        this.assistanceRequest = assistanceRequest;
    }

    /** Returns the incident the message is about, or null. */
    public Incident getIncident() {
        return incident;
    }

    /** Sets the incident the message is about, or null. */
    public void setIncident(Incident incident) {
        this.incident = incident;
    }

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

    @Override
    public int hashCode() {
        return ChatMessage.class.getSimpleName().hashCode();
    }
}
