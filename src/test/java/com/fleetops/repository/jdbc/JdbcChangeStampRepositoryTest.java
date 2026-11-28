package com.fleetops.repository.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.AlertType;
import com.fleetops.domain.enums.ChangeSource;
import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.ChatMessage;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.repository.ChangeStamp;
import com.fleetops.repository.TestData;
import com.fleetops.repository.TestDatabase;
import com.fleetops.repository.hibernate.HibernateAlertRepository;
import com.fleetops.repository.hibernate.HibernateChatRepository;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import java.sql.SQLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The change probe on the real schema (H2 in MySQL mode): what moves the stamp and what does not (FR-43). */
@Tag("integration")
class JdbcChangeStampRepositoryTest {

    private final TestDatabase db = TestDatabase.get();
    private JdbcChangeStampRepository probe;
    private HibernateVesselRepository vessels;
    private User dispatcher;
    private Vessel aurora;

    @BeforeEach
    void setUp() throws SQLException {
        db.reset();
        probe = new JdbcChangeStampRepository(db.databaseManager());
        vessels = new HibernateVesselRepository(db.sessionFactory());
        dispatcher = TestData.saveUser(db.sessionFactory(), "dina", Role.DISPATCHER);
        aurora = TestData.saveVessel(db.sessionFactory(), "Aurora");
    }

    @Test
    void anEmptyDatabaseGivesEmptyMarksForTheGroupsWithNoRows() {
        ChangeStamp stamp = probe.read();

        assertEquals(ChangeStamp.Mark.EMPTY, stamp.mark(ChangeSource.ALERTS));
        assertEquals(ChangeStamp.Mark.EMPTY, stamp.mark(ChangeSource.CHAT));
        assertEquals(ChangeStamp.Mark.EMPTY, stamp.mark(ChangeSource.ZONES));
        assertEquals(1, stamp.mark(ChangeSource.VESSELS).count());
        assertEquals(aurora.getVesselId(), stamp.mark(ChangeSource.VESSELS).maxId());
    }

    @Test
    void readingTwiceWithoutAChangeGivesEqualStamps() {
        assertEquals(probe.read(), probe.read());
    }

    @Test
    void aNewAlertMovesOnlyTheAlertMark() {
        ChangeStamp before = probe.read();

        new HibernateAlertRepository(db.sessionFactory())
                .save(new Alert(AlertType.LOW_FUEL, AlertSeverity.WARNING, "Fuel is low", aurora));
        ChangeStamp after = probe.read();

        assertEquals(1, after.mark(ChangeSource.ALERTS).count());
        assertNotEquals(before.mark(ChangeSource.ALERTS), after.mark(ChangeSource.ALERTS));
        assertEquals(before.mark(ChangeSource.VESSELS), after.mark(ChangeSource.VESSELS));
        assertEquals(before.mark(ChangeSource.CHAT), after.mark(ChangeSource.CHAT));
    }

    @Test
    void changingAVesselMovesItsMarkEvenThoughNoRowWasAddedOrRemoved() {
        ChangeStamp before = probe.read();

        aurora.setFuelCurrentT(123);
        vessels.save(aurora);
        ChangeStamp after = probe.read();

        assertEquals(before.mark(ChangeSource.VESSELS).count(), after.mark(ChangeSource.VESSELS).count());
        assertEquals(before.mark(ChangeSource.VESSELS).maxId(), after.mark(ChangeSource.VESSELS).maxId());
        assertNotEquals(before.mark(ChangeSource.VESSELS), after.mark(ChangeSource.VESSELS));
    }

    @Test
    void aChatMessageMovesTheChatMark() {
        ChangeStamp before = probe.read();

        new HibernateChatRepository(db.sessionFactory()).save(new ChatMessage(aurora, dispatcher, "Hello"));
        ChangeStamp after = probe.read();

        assertEquals(1, after.mark(ChangeSource.CHAT).count());
        assertNotEquals(before.mark(ChangeSource.CHAT), after.mark(ChangeSource.CHAT));
    }

    @Test
    void movingOrRenamingAPortMovesThePortMark() {
        HibernatePortRepository ports = new HibernatePortRepository(db.sessionFactory());
        Port port = TestData.savePort(db.sessionFactory(), "Dubai");
        ChangeStamp before = probe.read();

        port.setLocation(TestData.point(25.3, 55.4));
        ports.save(port);
        ChangeStamp moved = probe.read();
        port.setName("Dubai Port");
        ports.save(port);
        ChangeStamp renamed = probe.read();

        assertNotEquals(before.mark(ChangeSource.PORTS), moved.mark(ChangeSource.PORTS));
        assertNotEquals(moved.mark(ChangeSource.PORTS), renamed.mark(ChangeSource.PORTS));
    }

    @Test
    void changesToUnwatchedTablesLeaveTheStampAlone() {
        ChangeStamp before = probe.read();

        TestData.saveUser(db.sessionFactory(), "omar", Role.VESSEL_OPERATOR);

        assertEquals(before, probe.read());
    }
}
