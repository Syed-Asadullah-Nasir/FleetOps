package com.fleetops.ui.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fleetops.domain.enums.Role;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.User;
import com.fleetops.domain.model.Vessel;
import com.fleetops.service.auth.UserService;
import com.fleetops.service.fleet.VesselService;
import com.fleetops.ui.common.Ui;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class UsersTabTest {

    private static User user(int id, String name, Role role) {
        User user = new User(name, "h", name.toUpperCase(), role);
        user.setUserId(id);
        return user;
    }

    @Test
    void theListShowsEveryAccountWithTheOperatorsVessel() throws Exception {
        UserService users = mock(UserService.class);
        VesselService vessels = mock(VesselService.class);
        User ada = user(1, "ada", Role.ADMINISTRATOR);
        User omar = user(2, "omar", Role.VESSEL_OPERATOR);
        Vessel cygnus = new Vessel("MV-3", "Cygnus", "Oil", 1000, 500, 1, 12, new GeoPoint(25, 55));
        cygnus.setVesselId(3);
        cygnus.setOperator(omar);
        when(users.listUsers()).thenReturn(List.of(ada, omar));
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of(cygnus));
        when(users.updateUser(anyInt(), anyString(), anyString())).thenReturn(omar);

        UsersTab[] tab = new UsersTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new UsersTab(users, vessels);
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 2);

        SwingUtilities.invokeAndWait(() -> {
            assertEquals("Administrator", tab[0].table().getValueAt(0, 2));
            assertEquals("MV-3 Cygnus", tab[0].table().getValueAt(1, 4));
            tab[0].table().setRowSelectionInterval(1, 1);
            tab[0].saveUser();
        });
        verify(users, timeout(5000)).updateUser(eq(2), eq("omar"), eq("OMAR"));
    }

    @Test
    void aNewAccountIsCreatedWithTheChosenRoleAndPassword() throws Exception {
        UserService users = mock(UserService.class);
        VesselService vessels = mock(VesselService.class);
        when(users.listUsers()).thenReturn(List.of());
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of());
        when(users.createUser(any(User.class), anyString())).thenAnswer(call -> call.getArgument(0));

        SwingUtilities.invokeAndWait(() -> {
            UsersTab tab = new UsersTab(users, vessels);
            tab.saveUser();
        });
        verify(users, timeout(5000)).createUser(any(User.class), eq(""));
    }

    @Test
    void setPasswordIsOnlyOfferedForASelectedUserAndGoesThroughTheService() throws Exception {
        UserService users = mock(UserService.class);
        VesselService vessels = mock(VesselService.class);
        User dina = user(2, "dina", Role.DISPATCHER);
        when(users.listUsers()).thenReturn(List.of(dina));
        when(vessels.searchVessels(null, null, null)).thenReturn(List.of());

        UsersTab[] tab = new UsersTab[1];
        SwingUtilities.invokeAndWait(() -> {
            tab[0] = new UsersTab(users, vessels);
            tab[0].hidePasswordDialogForTest();
            tab[0].shown();
        });
        Ui.waitFor(() -> tab[0].table().getRowCount() == 1);
        SwingUtilities.invokeAndWait(() -> {
            org.junit.jupiter.api.Assertions.assertFalse(tab[0].passwordButton().isEnabled(), "no user selected yet");
            tab[0].table().setRowSelectionInterval(0, 0);
            org.junit.jupiter.api.Assertions.assertTrue(tab[0].passwordButton().isEnabled());
            tab[0].setPasswordOfSelected("Fresh-Pa55".toCharArray(), "Fresh-Pa55".toCharArray());
        });

        verify(users, timeout(5000)).setPassword(2, "Fresh-Pa55", "Fresh-Pa55");
        Ui.waitFor(() -> tab[0].passwordMessage() != null);
        assertEquals("The new password of dina is set. Tell the user in person.", tab[0].passwordMessage());
    }
}
