package com.fleetops.repository.hibernate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fleetops.domain.enums.AssistanceType;
import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.enums.IncidentSeverity;
import com.fleetops.domain.enums.IncidentType;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Incident;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("integration")
class HibernateChatAndAuditRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private HibernateChatRepository chat;
    private HibernateAuditLogRepository audit;
    private User dispatcher;
    private User operator;
    private Vessel aurora;
    private Vessel borealis;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        chat = new HibernateChatRepository(db.sessionFactory());
        audit = new HibernateAuditLogRepository(db.sessionFactory());
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        operator = TestData.saveUser(db.sessionFactory(), "omar", Role.VESSEL_OPERATOR);
        aurora = TestData.saveVessel(db.sessionFactory(), "Aurora");
        borealis = TestData.saveVessel(db.sessionFactory(), "Borealis");
    }

    private ChatMessage message(Vessel vessel, User sender, String body, LocalDateTime sentAt) {
        ChatMessage m = new ChatMessage(vessel, sender, body);
        m.setSentAt(sentAt);
        return chat.save(m);
    }

    @Test
    void findByVesselReturnsTheConversationOldestFirst() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        message(aurora, operator, "second", t.plusMinutes(1));
        message(borealis, operator, "other vessel", t.plusMinutes(2));
        message(aurora, dispatcher, "first", t);
        message(aurora, operator, "third", t.plusMinutes(5));

        List<ChatMessage> conversation = chat.findByVessel(aurora.getVesselId());

        assertEquals(List.of("first", "second", "third"), conversation.stream().map(ChatMessage::getBody).toList());
        assertEquals("dina", conversation.get(0).getSender().getUsername());
        assertTrue(chat.findByVessel(999).isEmpty());
    }

    @Test
    void findAfterReturnsTheNewerMessagesOfAllVesselsInTheOrderTheyWereSaved() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        ChatMessage first = message(aurora, operator, "one", t.plusMinutes(9));
        message(borealis, operator, "two", t);
        message(aurora, dispatcher, "three", t.plusMinutes(3));

        assertEquals(List.of("one", "two", "three"), chat.findAfter(0).stream().map(ChatMessage::getBody).toList());
        assertEquals(List.of("two", "three"),
                chat.findAfter(first.getMessageId()).stream().map(ChatMessage::getBody).toList());
        assertTrue(chat.findAfter(first.getMessageId() + 2).isEmpty());
    }

    @Test
    void chatMessagesKeepTheirIncidentAndRequestContext() {
        Incident incident = new HibernateIncidentRepository(db.sessionFactory()).save(new Incident(aurora, null,
                operator, IncidentType.MEDICAL, "Injury", TestData.point(25, 55), IncidentSeverity.CRITICAL));
        AssistanceRequest request = new HibernateAssistanceRequestRepository(db.sessionFactory())
                .save(new AssistanceRequest(aurora, incident, operator, AssistanceType.MEDICAL));
        ChatMessage m = new ChatMessage(aurora, operator, "Need a doctor");
        m.setIncident(incident);
        m.setAssistanceRequest(request);
        chat.save(m);
        message(aurora, dispatcher, "no context", LocalDateTime.of(2030, 1, 1, 0, 0));

        List<ChatMessage> conversation = chat.findByVessel(aurora.getVesselId());

        assertEquals(incident.getIncidentId(), conversation.get(0).getIncident().getIncidentId());
        assertEquals(request.getRequestId(), conversation.get(0).getAssistanceRequest().getRequestId());
        assertNull(conversation.get(1).getIncident());
        assertNull(conversation.get(1).getAssistanceRequest());
    }

    @Test
    void findByEntityReturnsTheHistoryOfOneRecordOldestFirst() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        log(AuditEntityType.INCIDENT, 7, "ACKNOWLEDGED", t.plusMinutes(5));
        log(AuditEntityType.INCIDENT, 8, "ACKNOWLEDGED", t.plusMinutes(6));
        log(AuditEntityType.ALERT, 7, "RESOLVED", t.plusMinutes(7));
        log(AuditEntityType.INCIDENT, 7, "OPEN", t);

        List<AuditLog> history = audit.findByEntity(AuditEntityType.INCIDENT, 7);

        assertEquals(List.of("OPEN", "ACKNOWLEDGED"), history.stream().map(AuditLog::getAction).toList());
        assertEquals("dina", history.get(0).getUser().getUsername());
        assertTrue(audit.findByEntity(AuditEntityType.VOYAGE, 7).isEmpty());
    }

    @Test
    void findRecentGivesTheNewestEntriesFirstWithAnOptionalKindAndALimit() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 20, 10, 0);
        log(AuditEntityType.INCIDENT, 7, "OPEN", t);
        log(AuditEntityType.ALERT, 7, "RESOLVED", t.plusMinutes(7));
        log(AuditEntityType.INCIDENT, 8, "ACKNOWLEDGED", t.plusMinutes(6));

        assertEquals(List.of("RESOLVED", "ACKNOWLEDGED"),
                audit.findRecent(null, 2).stream().map(AuditLog::getAction).toList());
        assertEquals(List.of("ACKNOWLEDGED", "OPEN"),
                audit.findRecent(AuditEntityType.INCIDENT, 10).stream().map(AuditLog::getAction).toList());
        assertEquals("dina", audit.findRecent(null, 1).get(0).getUser().getUsername());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> audit.findRecent(null, 0));
    }

    @Test
    void auditEntriesKeepOldAndNewValues() {
        AuditLog entry = new AuditLog(dispatcher, AuditEntityType.VOYAGE, 3, "OVERRIDE", "NO_ROUTE", "OVERRIDDEN");
        audit.save(entry);

        AuditLog loaded = audit.findByEntity(AuditEntityType.VOYAGE, 3).get(0);

        assertEquals("NO_ROUTE", loaded.getOldValue());
        assertEquals("OVERRIDDEN", loaded.getNewValue());
    }

    private void log(AuditEntityType type, int id, String action, LocalDateTime at) {
        AuditLog l = new AuditLog(dispatcher, type, id, action, null, null);
        l.setLoggedAt(at);
        audit.save(l);
    }
}
