package com.fleetops.ui.dispatcher;

import com.fleetops.domain.enums.AlertSeverity;
import com.fleetops.domain.enums.RouteStatus;
import com.fleetops.domain.enums.VoyageStatus;
import com.fleetops.domain.model.Alert;
import com.fleetops.domain.model.GeoPoint;
import com.fleetops.domain.model.Port;
import com.fleetops.domain.model.Vessel;
import com.fleetops.domain.model.Voyage;
import com.fleetops.exception.ValidationException;
import com.fleetops.service.fleet.MapSnapshot;
import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.service.voyage.DiversionCategory;
import com.fleetops.service.voyage.DiversionOption;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.FuelCheck;
import com.fleetops.ui.map.MapFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The texts of the Dispatcher screen: voyage titles, distances, arrival times, fuel checks (FR-37),
 * diversion options (FR-27, FR-28, FR-79), the clock state (FR-57) and alert lines. It only formats what
 * the services returned and reads the typed departure time; it decides nothing (no Swing, unit-tested).
 */
public final class DispatcherText {

    /** How a departure time is typed and shown, for example {@code 2026-12-01 08:00}. */
    public static final String DEPARTURE_PATTERN = "yyyy-MM-dd HH:mm";

    /** Shown where a value does not exist, for example the arrival time of a voyage without a route. */
    public static final String NOT_AVAILABLE = "not available";

    /** The advice when no option is within the fuel range (rule 7 of the diversion recommendation). */
    public static final String ASK_FOR_ASSISTANCE = "No option is within the fuel range. Ask the Vessel Operator to "
            + "request assistance (refuelling).";

    private static final DateTimeFormatter DEPARTURE = DateTimeFormatter.ofPattern(DEPARTURE_PATTERN, Locale.ROOT);
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.ENGLISH);

    private DispatcherText() {
    }

    /**
     * Reads a typed departure time.
     *
     * @param text for example {@code 2026-12-01 08:00}
     * @return the time
     * @throws ValidationException if the text is empty or not in that form, with a message that shows the form
     */
    public static LocalDateTime parseDeparture(String text) {
        if (text == null || text.isBlank()) {
            throw new ValidationException("departureTime", "Please enter the departure time, for example 2026-12-01 08:00.");
        }
        try {
            return LocalDateTime.parse(text.trim(), DEPARTURE);
        } catch (DateTimeParseException e) {
            throw new ValidationException("departureTime",
                    "Please enter the departure time as year-month-day and hours:minutes, for example 2026-12-01 08:00.");
        }
    }

    /**
     * Formats a time for the departure field.
     *
     * @param time the time
     * @return for example {@code 2026-12-01 08:00}
     */
    public static String departure(LocalDateTime time) {
        return time == null ? "" : DEPARTURE.format(time);
    }

    /**
     * Formats a date and time for reading.
     *
     * @param time the time, or {@code null}
     * @return for example {@code 01 Dec 2026, 08:00}, or {@value #NOT_AVAILABLE}
     */
    public static String dateTime(LocalDateTime time) {
        return time == null ? NOT_AVAILABLE : SHOWN.format(time);
    }

    /**
     * Formats a time in a list.
     *
     * @param time the time, or {@code null}
     * @return for example {@code 01 Dec, 08:00}, or an empty text
     */
    public static String shortTime(LocalDateTime time) {
        return time == null ? "" : TIME.format(time);
    }

    /**
     * Names a vessel in lists.
     *
     * @param vessel the vessel, or {@code null}
     * @return for example {@code MV-3 Cygnus}
     */
    public static String vessel(Vessel vessel) {
        return vessel == null ? "-" : vessel.getCode() + " " + vessel.getName();
    }

    /**
     * Names a vessel in the vessel choice, with its cargo as in the mockup.
     *
     * @param vessel the vessel
     * @return for example {@code MV-3 Cygnus (LNG)}
     */
    public static String vesselChoice(Vessel vessel) {
        return vessel(vessel) + " (" + vessel.getCargoType() + ")";
    }

    /**
     * Names where a voyage starts.
     *
     * @param voyage the voyage
     * @return the origin port, or "Current position" with the position the route started from
     */
    public static String origin(Voyage voyage) {
        if (voyage.getOrigin() != null) {
            return voyage.getOrigin().getName();
        }
        GeoPoint from = voyage.getOriginPoint();
        return from == null ? "Current position" : "Current position " + MapFormat.position(from);
    }

    /**
     * Gives a voyage a short title; the origin is shown separately, because a position is long.
     *
     * @param voyage the voyage
     * @return for example {@code V-12 · MV-3 Cygnus → Muscat}
     */
    public static String title(Voyage voyage) {
        String destination = voyage.getDestination() == null ? "-" : voyage.getDestination().getName();
        return "V-" + voyage.getVoyageId() + " · " + vessel(voyage.getVessel()) + " → " + destination;
    }

    /**
     * Describes the status of a voyage, with its route status when that matters (FR-31).
     *
     * @param voyage the voyage
     * @return for example {@code Held · no route} or {@code In transit · overridden}
     */
    public static String status(Voyage voyage) {
        String status = MapFormat.words(voyage.getStatus());
        RouteStatus route = voyage.getRouteStatus();
        if (route == RouteStatus.NO_ROUTE) {
            return status + " · no route";
        }
        if (route == RouteStatus.OVERRIDDEN) {
            return status + " · overridden";
        }
        return status;
    }

    /**
     * Describes the status of a voyage with what the map knows about its vessel. Display only; the service
     * statuses stay as they are. A vessel already at its destination port shows "At destination - " and the port name
     * until the next clock step completes the voyage (FR-59); a vessel waiting at another port outside every
     * zone shows "At port · waiting for a route" instead of "no route".
     *
     * @param voyage the voyage
     * @param vessel the vessel on the map, or {@code null} if the map does not show it
     * @return the status text
     */
    public static String status(Voyage voyage, MapSnapshot.VesselMark vessel) {
        if (!finished(voyage) && atDestination(voyage, vessel)) {
            return "At destination - " + voyage.getDestination().getName();
        }
        if (!finished(voyage) && vessel != null && vessel.state() == VesselState.SHELTERING) {
            return "At port · waiting for a route";
        }
        return status(voyage);
    }

    /**
     * Tells whether the status of a voyage is shown as a problem (red): no route, unless the vessel is already
     * at its destination or waiting safely at a port.
     *
     * @param voyage the voyage
     * @param vessel the vessel on the map, or {@code null}
     * @return {@code true} for red
     */
    public static boolean statusIsProblem(Voyage voyage, MapSnapshot.VesselMark vessel) {
        return voyage.getRouteStatus() == RouteStatus.NO_ROUTE && !finished(voyage) && !atDestination(voyage, vessel)
                && (vessel == null || vessel.state() != VesselState.SHELTERING);
    }

    private static boolean atDestination(Voyage voyage, MapSnapshot.VesselMark vessel) {
        return vessel != null && vessel.atPort() != null && voyage.getDestination() != null
                && vessel.atPort().portId() == voyage.getDestination().getPortId();
    }

    /**
     * Tells whether a voyage is finished, so its actions are hidden. The services still refuse every action
     * on a finished voyage (NFR-11).
     *
     * @param voyage the voyage
     * @return {@code true} for Completed and Cancelled
     */
    public static boolean finished(Voyage voyage) {
        return voyage.getStatus() == VoyageStatus.COMPLETED || voyage.getStatus() == VoyageStatus.CANCELLED;
    }

    /**
     * Formats the distance of a voyage.
     *
     * @param voyage the voyage
     * @return for example {@code 322 NM}, or {@value #NOT_AVAILABLE} without a route
     */
    public static String distance(Voyage voyage) {
        Double nm = voyage.getDistanceNm();
        return voyage.getRouteStatus() == RouteStatus.NO_ROUTE || nm == null ? NOT_AVAILABLE : MapFormat.distance(nm);
    }

    /**
     * Formats the estimated arrival of a voyage (FR-25).
     *
     * @param voyage the voyage
     * @return the time, or {@value #NOT_AVAILABLE} without a route
     */
    public static String eta(Voyage voyage) {
        return voyage.getRouteStatus() == RouteStatus.NO_ROUTE ? NOT_AVAILABLE : dateTime(voyage.getEta());
    }

    /**
     * Describes the fuel check stored with a voyage (FR-34, FR-35, FR-37).
     *
     * @param voyage the voyage
     * @return for example {@code 57 t needed: enough with the reserve} or {@code 900 t needed: 120 t short}
     */
    public static String fuelCheck(Voyage voyage) {
        if (voyage.getRouteStatus() == RouteStatus.NO_ROUTE || voyage.getEstFuelT() == null) {
            return NOT_AVAILABLE;
        }
        String needed = MapFormat.fuel(voyage.getEstFuelT()) + " needed";
        if (Boolean.FALSE.equals(voyage.getFuelSufficient())) {
            double shortfall = voyage.getFuelShortfallT() == null ? 0 : voyage.getFuelShortfallT();
            return needed + ": not enough fuel, " + MapFormat.fuel(shortfall) + " short";
        }
        return needed + ": enough fuel on board with the reserve";
    }

    /**
     * Tells whether the stored fuel check failed (FR-35), so the screen can show it in the warning colour.
     *
     * @param voyage the voyage
     * @return {@code true} if the voyage has a route and the fuel is not sufficient
     */
    public static boolean fuelShort(Voyage voyage) {
        return voyage.getRouteStatus() != RouteStatus.NO_ROUTE && Boolean.FALSE.equals(voyage.getFuelSufficient());
    }

    /**
     * Names the category of a diversion option. "Needs override" is shown as Dangerous, because the route
     * enters an active restricted area or the fuel cannot reach it (FR-29, FR-79).
     *
     * @param category the category
     * @return {@code Recommended}, {@code Available}, {@code Dangerous} or {@code Hold}
     */
    public static String category(DiversionCategory category) {
        return switch (category) {
            case RECOMMENDED -> "Recommended";
            case AVAILABLE -> "Available";
            case NEEDS_OVERRIDE -> "Dangerous";
            case HOLD -> "Hold";
        };
    }

    /**
     * Names what a diversion option does.
     *
     * @param option the option
     * @return for example {@code Divert to Doha}, {@code Exit the zone and hold outside}, {@code Hold position}
     */
    public static String option(DiversionOption option) {
        return switch (option.kind()) {
            case PORT -> "Divert to " + option.port().getName();
            case EXIT_AND_HOLD -> "Exit the zone and hold outside";
            case HOLD_HERE -> "Hold position";
            case STAY_AT_PORT -> "Stay at " + option.port().getName();
            case REQUEST_EXIT_ROUTE -> "Request exit route to " + option.port().getName();
            case PROCEED_THROUGH -> "Proceed through the restricted area to " + option.port().getName();
        };
    }

    /**
     * Formats the fuel needed for an option.
     *
     * @param fuel the fuel check of the option
     * @return for example {@code 57 t}
     */
    public static String fuelNeeded(FuelCheck fuel) {
        return MapFormat.fuel(fuel.estimateT());
    }

    /**
     * Compares the fuel needed for an option with the fuel on board and the reserve (FR-34, FR-79).
     *
     * @param fuel the fuel check of the option
     * @return for example {@code OK (7,200 t on board, 500 t reserve)} or {@code 120 t short (...)}
     */
    public static String fuelVerdict(FuelCheck fuel) {
        String detail = " (" + MapFormat.fuel(fuel.onBoardT()) + " on board, " + MapFormat.fuel(fuel.reserveT()) + " reserve)";
        return fuel.isSufficient() ? "OK" + detail : MapFormat.fuel(fuel.shortfallT()) + " short" + detail;
    }

    /**
     * Says in a few words whether the fuel covers an option, for the option table (FR-79).
     *
     * @param fuel the fuel check of the option
     * @return {@code OK} or for example {@code 120 t short}
     */
    public static String fuelShortVerdict(FuelCheck fuel) {
        return fuel.isSufficient() ? "OK" : MapFormat.fuel(fuel.shortfallT()) + " short";
    }

    /**
     * Gives the fuel on board and the reserve the options are compared with (FR-34).
     *
     * @param fuel the fuel check of any option of the vessel
     * @return for example {@code Fuel on board 7,200 t, reserve 500 t.}
     */
    public static String fuelOnBoard(FuelCheck fuel) {
        return "Fuel on board " + MapFormat.fuel(fuel.onBoardT()) + ", reserve " + MapFormat.fuel(fuel.reserveT()) + ".";
    }

    /**
     * Formats the fuel range of a vessel for the options (rule 7 of the diversion recommendation).
     *
     * @param rangeNm the distance the fuel above the reserve lasts
     * @return for example {@code Fuel range: 7,100 NM with the fuel above the reserve.}
     */
    public static String fuelRange(double rangeNm) {
        return String.format(Locale.ROOT, "Fuel range: %,d NM with the fuel above the reserve.", Math.round(Math.max(0, rangeNm)));
    }

    /**
     * Tells whether a recommendation offers options to move but none of them is within the fuel range, so the
     * Dispatcher is advised to ask the Vessel Operator to request assistance (rule 7).
     *
     * @param recommendation the recommendation from the service
     * @return {@code true} if there is at least one option other than holding here and none is within range
     */
    public static boolean noOptionWithinFuelRange(DiversionRecommendation recommendation) {
        List<DiversionOption> moves = recommendation.options().stream()
                .filter(o -> o.kind() != DiversionOption.Kind.HOLD_HERE && o.kind() != DiversionOption.Kind.STAY_AT_PORT)
                .toList();
        return !moves.isEmpty() && moves.stream().noneMatch(DiversionOption::withinFuelRange);
    }

    /**
     * Describes the result of a recalculation (FR-30, FR-73).
     *
     * @param voyage the voyage returned by the recalculation
     * @return for example {@code V-12 MV-3: route found (322 NM).} or {@code V-12 MV-3: still no route. <cause>}
     */
    public static String recalculated(Voyage voyage) {
        return recalculatedLine(voyage);
    }

    /**
     * The summary of "Recalculate all" on the Voyages tab (approved extension).
     *
     * @param summary what the service did
     * @return for example {@code 4 voyages recalculated: 3 with a route, 1 still without a route.} followed by the
     *         voyages still without a route, those left as they are and those that failed, one per line
     */
    public static String recalculationSummary(com.fleetops.service.voyage.RecalculationSummary summary) {
        int done = summary.recalculated();
        if (done == 0 && summary.skipped().isEmpty() && summary.failed().isEmpty()) {
            return "There is no unfinished voyage to recalculate.";
        }
        StringBuilder text = new StringBuilder();
        text.append(done == 1 ? "1 voyage" : done + " voyages").append(" recalculated: ").append(summary.routed())
                .append(" with a route, ").append(summary.stillNoRoute().size()).append(" still without a route.");
        section(text, "Still no route:", summary.stillNoRoute());
        section(text, "Left as they are:", summary.skipped());
        section(text, "Could not be recalculated:", summary.failed());
        return text.toString();
    }

    private static void section(StringBuilder text, String title, List<String> lines) {
        if (!lines.isEmpty()) {
            text.append("\n\n").append(title);
            lines.forEach(line -> text.append("\n- ").append(line));
        }
    }

    private static String recalculatedLine(Voyage voyage) {
        String name = "V-" + voyage.getVoyageId() + " " + voyage.getVessel().getCode();
        if (voyage.getRouteStatus() == RouteStatus.NO_ROUTE) {
            String cause = voyage.getRouteMessage();
            return name + ": still no route" + (voyage.getStatus() == VoyageStatus.HELD ? ", stays held" : "") + "."
                    + (cause == null || cause.isBlank() ? "" : " " + cause.trim());
        }
        return name + ": route found (" + distance(voyage) + ")" + (voyage.getStatus() == VoyageStatus.HELD ? "" : ", "
                + MapFormat.words(voyage.getStatus()).toLowerCase(Locale.ROOT)) + ".";
    }

    /**
     * Describes the clock (FR-57, FR-87).
     *
     * @param running whether it runs
     * @param speed simulated seconds per real second
     * @return for example {@code Running at 600× (1 s = 10 min)} or {@code Paused (600×)}
     */
    public static String clock(boolean running, double speed) {
        String factor = String.format(Locale.ROOT, "%d×", Math.round(speed));
        return running ? "Running at " + factor + " (" + speedMeaning(speed) + ")" : "Paused (" + factor + ")";
    }

    /**
     * Explains a clock speed in words.
     *
     * @param speed simulated seconds per real second
     * @return for example {@code 1 s = 10 min}, {@code 1 s = 1 h} or {@code 1 s = 30 s}
     */
    public static String speedMeaning(double speed) {
        long seconds = Math.round(speed);
        if (seconds >= 3600 && seconds % 3600 == 0) {
            return "1 s = " + seconds / 3600 + " h";
        }
        if (seconds >= 60 && seconds % 60 == 0) {
            return "1 s = " + seconds / 60 + " min";
        }
        return "1 s = " + seconds + " s";
    }

    /**
     * Names the colour state of a vessel as in the map legend (FR-54).
     *
     * @param state the state
     * @return for example {@code Route blocked}
     */
    public static String state(VesselState state) {
        return state.label();
    }

    /**
     * Names the severity of an alert in capitals, as in the mockup.
     *
     * @param severity the severity
     * @return for example {@code CRITICAL}
     */
    public static String severity(AlertSeverity severity) {
        return severity == null ? "" : severity.name();
    }

    /**
     * Gives an alert a short headline for the dashboard list (FR-41, FR-43).
     *
     * @param alert the alert
     * @return for example {@code No route – MV-3 Cygnus}
     */
    public static String alertHeadline(Alert alert) {
        String type = MapFormat.words(alert.getType());
        return alert.getVessel() == null ? type : type + " – " + vessel(alert.getVessel());
    }

    /**
     * Describes the voyages offered for a recalculation (FR-73).
     *
     * @param voyages the voyages from {@code voyagesToRecheck}, not empty
     * @return a sentence for the banner
     */
    public static String recheck(Collection<Voyage> voyages) {
        String list = voyages.stream()
                .sorted(Comparator.comparingInt(Voyage::getVoyageId))
                .map(v -> "V-" + v.getVoyageId() + " " + v.getVessel().getCode() + " (" + status(v) + ")")
                .collect(Collectors.joining(", "));
        String count = voyages.size() == 1 ? "1 voyage is" : voyages.size() + " voyages are";
        return count + " held or without a route: " + list + ". If a restricted area was deactivated or deleted, "
                + "a route may be possible now.";
    }

    /**
     * Gives the one-line summary of the FR-73 banner.
     *
     * @param count how many voyages are held or have no route
     * @return for example {@code 8 voyages held or without a route}
     */
    public static String recheckSummary(int count) {
        return (count == 1 ? "1 voyage" : count + " voyages") + " held or without a route";
    }

    /**
     * The origin "current position" of a vessel at a port (origin rule, approved extension).
     *
     * @param portName the port the vessel is at
     * @return for example {@code Current position, at port Doha}
     */
    public static String atPortOrigin(String portName) {
        return "Current position, at port " + portName;
    }

    /**
     * Finds the port nearest to a point clicked on the map, so origin and destination are chosen by
     * clicking (FR-23) and never typed.
     *
     * @param ports the ports to choose from
     * @param point the clicked point
     * @return the nearest port, or {@code null} if there is none
     */
    public static Port nearestPort(List<Port> ports, GeoPoint point) {
        if (point == null) {
            return null;
        }
        return ports.stream()
                .filter(p -> p.getLocation() != null)
                .min(Comparator.comparingDouble(p -> p.getLocation().distanceNmTo(point)))
                .orElse(null);
    }
}
