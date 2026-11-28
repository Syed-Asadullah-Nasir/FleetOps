package com.fleetops.domain.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Generic checks for all entities: every getter returns what its setter stored, and objects
 * with an id are equal exactly when their saved ids match.
 */
@Tag("unit")
class ModelBeanTest {

    /** Entity class and the name of its id property. */
    static Stream<Arguments> entities() {
        return Stream.of(
                Arguments.of(User.class, "userId"),
                Arguments.of(Vessel.class, "vesselId"),
                Arguments.of(Port.class, "portId"),
                Arguments.of(Waypoint.class, "waypointId"),
                Arguments.of(RestrictedArea.class, "areaId"),
                Arguments.of(NavigableArea.class, "areaId"),
                Arguments.of(Voyage.class, "voyageId"),
                Arguments.of(VoyageEvent.class, "eventId"),
                Arguments.of(Alert.class, "alertId"),
                Arguments.of(AlertRule.class, "ruleId"),
                Arguments.of(Incident.class, "incidentId"),
                Arguments.of(AssistanceRequest.class, "requestId"),
                Arguments.of(ChatMessage.class, "messageId"),
                Arguments.of(SystemSetting.class, "settingId"),
                Arguments.of(AuditLog.class, "auditId"),
                Arguments.of(Report.class, "reportId"),
                Arguments.of(SettingsSnapshot.class, "snapshotId"));
    }

    private static String cap(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static Method find(Class<?> type, String name, int params) {
        for (Method m : type.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == params) {
                return m;
            }
        }
        return null;
    }

    private static Method getter(Class<?> type, String property) {
        Method m = find(type, "get" + cap(property), 0);
        return m != null ? m : find(type, "is" + cap(property), 0);
    }

    /** Builds a sample value of the given type that differs from the default, or null to skip the field. */
    private static Object sample(Field field, Object currentValue) throws Exception {
        Class<?> t = field.getType();
        if (t == int.class) {
            return 7;
        } else if (t == double.class) {
            return 3.5;
        } else if (t == boolean.class) {
            return !(Boolean) currentValue;
        } else if (t == String.class) {
            return "text-" + field.getName();
        } else if (t == LocalDateTime.class) {
            return LocalDateTime.of(2026, 1, 2, 3, 4, 5);
        } else if (t == Double.class) {
            return 2.5;
        } else if (t == Boolean.class) {
            return Boolean.TRUE;
        } else if (t == byte[].class) {
            return new byte[] {1, 2, 3};
        } else if (t.isEnum()) {
            Object[] constants = t.getEnumConstants();
            return constants[constants.length - 1];
        } else if (t == GeoPoint.class) {
            return new GeoPoint(1, 2);
        } else if (t == List.class) {
            Class<?> element = (Class<?>) ((ParameterizedType) field.getGenericType()).getActualTypeArguments()[0];
            if (element == GeoPoint.class) {
                return null; // polygon corners are validated and tested in the area tests
            }
            List<Object> list = new ArrayList<>();
            list.add(element.getDeclaredConstructor().newInstance());
            return list;
        } else if (t.getPackageName().equals("com.fleetops.domain.model")) {
            return t.getDeclaredConstructor().newInstance();
        }
        return null;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void everyGetterReturnsWhatItsSetterStored(Class<?> type, String idProperty) throws Exception {
        Object bean = type.getDeclaredConstructor().newInstance();
        int checked = 0;

        for (Field field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                continue;
            }
            Method setter = find(type, "set" + cap(field.getName()), 1);
            Method getter = getter(type, field.getName());
            if (setter == null || getter == null) {
                continue;
            }
            Object value = sample(field, getter.invoke(bean));
            if (value == null) {
                continue;
            }

            setter.invoke(bean, value);
            Object actual = getter.invoke(bean);

            if (value instanceof byte[] bytes) {
                assertArrayEquals(bytes, (byte[]) actual, type.getSimpleName() + "." + field.getName());
            } else {
                assertEquals(value, actual, type.getSimpleName() + "." + field.getName());
            }
            checked++;
        }
        assertTrue(checked >= 3, type.getSimpleName() + " has too few accessors checked: " + checked);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void objectsAreEqualOnlyWhenTheirSavedIdsMatch(Class<?> type, String idProperty) throws Exception {
        Method setId = find(type, "set" + cap(idProperty), 1);
        if (setId == null) {
            fail("No setter for " + idProperty + " on " + type.getSimpleName());
        }
        Object a = type.getDeclaredConstructor().newInstance();
        Object b = type.getDeclaredConstructor().newInstance();

        assertEquals(a, a);
        assertNotEquals(a, b, "unsaved objects are only equal to themselves");
        assertNotEquals(a, null);
        assertFalse(a.equals("text"));

        setId.invoke(a, 5);
        setId.invoke(b, 5);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());

        setId.invoke(b, 6);
        assertNotEquals(a, b);

        setId.invoke(a, 0);
        setId.invoke(b, 0);
        assertNotEquals(a, b);
    }
}
