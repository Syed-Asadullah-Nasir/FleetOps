package com.fleetops.repository;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.repository.hibernate.HibernatePortRepository;
import com.fleetops.repository.hibernate.HibernateUserRepository;
import com.fleetops.repository.hibernate.HibernateVesselRepository;
import com.fleetops.repository.hibernate.HibernateVoyageRepository;
import java.time.LocalDateTime;
import org.hibernate.SessionFactory;

/** Small helpers that save ready-made objects for repository tests. */
public final class TestData {

    private TestData() {
    }

    public static GeoPoint point(double lat, double lng) {
        return new GeoPoint(lat, lng);
    }

    public static User saveUser(SessionFactory sf, String username, Role role) {
        return new HibernateUserRepository(sf).save(new User(username, "salt:hash", "Full " + username, role));
    }

    public static Vessel saveVessel(SessionFactory sf, String name) {
        return new HibernateVesselRepository(sf)
                .save(new Vessel("V-" + name, name, "Container", 500, 300, 0.25, 14, point(25.0, 55.0)));
    }

    public static Port savePort(SessionFactory sf, String name) {
        return new HibernatePortRepository(sf).save(new Port("P-" + name, name, "UAE", point(25.27, 55.30)));
    }

    public static Voyage saveVoyage(SessionFactory sf, Vessel vessel, Port origin, Port destination, User planner) {
        return new HibernateVoyageRepository(sf)
                .save(new Voyage(vessel, origin, destination, planner, LocalDateTime.of(2026, 11, 20, 8, 0)));
    }
}
