package com.fleetops.ui.operator;

import com.fleetops.service.fleet.MapSnapshot.VesselState;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapStyle;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;

/**
 * The "Vessel and voyage" card of the Operator screen (FR-51, FR-55): everything the operator needs to know about
 * the assigned vessel, in four sections. <b>Vessel:</b> position and when it was last reported, speed and heading,
 * location ("At sea", "At port ..."), status and marker colour. <b>Voyage:</b> route, departure, status as the
 * Dispatcher sees it, estimated arrival, distance, the distance still to go with a progress bar, and the route check.
 * <b>Fuel:</b> on board (with a bar when the tank size is known) and the voyage's fuel check. <b>Active alerts:</b>
 * the vessel's open alerts, critical ones in red. The blue sentence says why a docked vessel is in port. The card
 * scrolls when its panel is small. It only shows an {@link OperatorStatus} and {@link OperatorDetails}; it loads
 * nothing.
 */
public class StatusPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int TEXT_WIDTH = 360;
    private static final Color DOCKED_BACKGROUND = new Color(0xE8, 0xF1, 0xFB);
    private static final int BAR_SCALE = 1000;

    /** Shows the vessel name. */
    private final JLabel vesselName = new JLabel(" ");
    /** Shows the cargo. */
    private final JLabel cargo = new JLabel(" ");
    /** Shows the marker chip. */
    private final JLabel markerChip = new JLabel(" ");
    /** The position label. */
    private final JLabel positionValue = new JLabel();
    /** The updated label. */
    private final JLabel updatedValue = new JLabel();
    /** The speed label. */
    private final JLabel speedValue = new JLabel();
    /** The location label. */
    private final JLabel locationValue = new JLabel();
    /** The vessel status label. */
    private final JLabel vesselStatusValue = new JLabel();
    /** The route label. */
    private final WrappedLabel routeValue = new WrappedLabel(" ", TEXT_WIDTH - 110);
    /** The departure label. */
    private final JLabel departureValue = new JLabel();
    /** The status label. */
    private final JLabel statusValue = new JLabel();
    /** The ETA label. */
    private final JLabel etaValue = new JLabel();
    /** The distance label. */
    private final JLabel distanceValue = new JLabel();
    /** The progress bar. */
    private final JProgressBar progressBar = new JProgressBar(0, BAR_SCALE);
    /** The remaining label. */
    private final JLabel remainingValue = new JLabel();
    /** The route check label. */
    private final WrappedLabel routeCheckValue = new WrappedLabel(" ", TEXT_WIDTH - 110);
    /** The fuel bar. */
    private final JProgressBar fuelBar = new JProgressBar(0, BAR_SCALE);
    /** The fuel label. */
    private final JLabel fuelValue = new JLabel();
    /** The fuel check label. */
    private final WrappedLabel fuelCheckValue = new WrappedLabel(" ", TEXT_WIDTH - 110);
    /** The reserve label. */
    private final JLabel reserveValue = new JLabel("-");
    /** The range label. */
    private final JLabel rangeValue = new JLabel("-");
    /** The alert list. */
    private final JPanel alertList = new JPanel();
    /** The docked label. */
    private final WrappedLabel dockedLabel = new WrappedLabel(" ", TEXT_WIDTH - 20);
    /** The docked box. */
    private final JPanel dockedBox = new JPanel(new BorderLayout());
    /** The content. */
    private final JPanel content = new JPanel();
    /** The docked text. */
    private String dockedText;
    /** The alert texts. */
    private final List<String> alertTexts = new ArrayList<>();

    /** Creates the card, empty. Called on the Swing thread. */
    public StatusPanel() {
        super(new BorderLayout());
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(Theme.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(10, 14, 12, 14));

        JLabel title = UiKit.heading("Vessel and voyage");
        vesselName.setFont(Theme.font(Font.BOLD, 18));
        cargo.setForeground(Theme.TEXT_MUTED);
        markerChip.setOpaque(true);
        markerChip.setForeground(Color.WHITE);
        markerChip.setFont(Theme.font(Font.BOLD, Theme.FONT_SIZE - 1));
        markerChip.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        JPanel nameRow = new JPanel(new BorderLayout(8, 0));
        nameRow.setOpaque(false);
        nameRow.add(vesselName, BorderLayout.WEST);
        JPanel chipHolder = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 2));
        chipHolder.setOpaque(false);
        chipHolder.add(markerChip);
        nameRow.add(chipHolder, BorderLayout.EAST);

        add(content, title);
        add(content, nameRow);
        add(content, cargo);

        dockedLabel.setForeground(Theme.TEXT);
        dockedBox.setBackground(DOCKED_BACKGROUND);
        dockedBox.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.PRIMARY, 2),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        dockedBox.add(dockedLabel, BorderLayout.CENTER);
        dockedBox.setVisible(false);
        content.add(Box.createVerticalStrut(6));
        add(content, dockedBox);

        // the voyage and the alerts first: they are what the operator checks most; the vessel's own data last
        progressBar.setPreferredSize(new Dimension(120, 10));
        progressBar.setForeground(Theme.PRIMARY);
        JPanel remainingRow = new JPanel(new BorderLayout(8, 0));
        remainingRow.setOpaque(false);
        remainingRow.add(remainingValue, BorderLayout.WEST);
        remainingRow.add(progressBar, BorderLayout.CENTER);
        section("Voyage", new UiKit.Form()
                .add("Route", routeValue)
                .add("Departure", departureValue)
                .add("Status", statusValue)
                .add("Estimated arrival", etaValue)
                .add("Distance", distanceValue)
                .add("Still to go", remainingRow)
                .add("Route check", routeCheckValue));

        alertList.setLayout(new BoxLayout(alertList, BoxLayout.Y_AXIS));
        alertList.setOpaque(false);
        section("Active alerts", alertList);

        fuelBar.setPreferredSize(new Dimension(120, 10));
        JPanel fuelRow = new JPanel(new BorderLayout(8, 0));
        fuelRow.setOpaque(false);
        fuelRow.add(fuelValue, BorderLayout.WEST);
        fuelRow.add(fuelBar, BorderLayout.CENTER);
        section("Fuel", new UiKit.Form()
                .add("On board", fuelRow)
                .add("Reserve", reserveValue)
                .add("Range", rangeValue)
                .add("Fuel check", fuelCheckValue));

        section("Vessel", new UiKit.Form()
                .add("Position", positionValue)
                .add("Last reported", updatedValue)
                .add("Speed · heading", speedValue)
                .add("Location", locationValue)
                .add("Vessel status", vesselStatusValue));

        JScrollPane scroll = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
        setMinimumSize(new Dimension(220, 120));
    }

    private static void add(JPanel column, JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        if (component instanceof JPanel panel && !(component instanceof UiKit.Form)) {
            panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        }
        column.add(component);
    }

    private void section(String name, JComponent body) {
        content.add(Box.createVerticalStrut(10));
        JLabel heading = UiKit.subheading(name);
        heading.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(0, 0, 3, 0)));
        heading.setMaximumSize(new Dimension(Integer.MAX_VALUE, heading.getPreferredSize().height));
        heading.setAlignmentX(LEFT_ALIGNMENT);
        content.add(heading);
        content.add(Box.createVerticalStrut(4));
        body.setAlignmentX(LEFT_ALIGNMENT);
        content.add(body);
    }

    /**
     * Shows the status of the operator's vessel without the extra lines.
     *
     * @param status the texts, or {@code null} to clear the card
     */
    public void show(OperatorStatus status) {
        show(status, null, null);
    }

    /**
     * Shows the status of the operator's vessel.
     *
     * @param status the texts, or {@code null} to clear the card
     * @param details the extra lines, or {@code null} for none
     * @param state the marker colour state, or {@code null} while the map has not loaded
     */
    public void show(OperatorStatus status, OperatorDetails details, VesselState state) {
        if (status == null) {
            clear();
            return;
        }
        vesselName.setText(status.title());
        cargo.setText(status.cargo());
        markerChip.setText(status.state());
        markerChip.setVisible(state != null);
        markerChip.setBackground(state == null ? Theme.TEXT_MUTED : MapStyle.vessel(state));
        positionValue.setText(status.position());
        speedValue.setText(status.speed() + " · " + status.heading());
        locationValue.setText(status.location());
        locationValue.setForeground(status.locationWarns() ? MapStyle.WARNING_TEXT : Theme.TEXT);
        statusValue.setText(status.voyageStatus());
        statusValue.setForeground(status.voyageProblem() ? Theme.ERROR : Theme.TEXT);
        etaValue.setText(status.eta());
        fuelValue.setText(status.fuel());
        fuelValue.setForeground(status.fuelLow() ? MapStyle.WARNING_TEXT : Theme.TEXT);
        fuelBar.setVisible(status.fuelFraction() >= 0);
        fuelBar.setValue((int) Math.round(Math.max(0, status.fuelFraction()) * BAR_SCALE));
        fuelBar.setForeground(status.fuelLow() ? MapStyle.VESSEL_LOW_FUEL : MapStyle.VESSEL_NORMAL);
        dockedText = status.docked();
        dockedLabel.setPlainText(dockedText == null ? " " : dockedText);
        dockedBox.setVisible(dockedText != null);
        showDetails(details);
        revalidate();
        repaint();
    }

    private void showDetails(OperatorDetails details) {
        boolean known = details != null;
        updatedValue.setText(known ? details.positionUpdated() : "");
        vesselStatusValue.setText(known ? details.vesselStatus() : "");
        setPlain(routeValue, known ? details.route() : " ");
        departureValue.setText(known ? details.departure() : "");
        distanceValue.setText(known ? details.distance() : "");
        remainingValue.setText(known ? details.remaining() : "");
        progressBar.setVisible(known && details.progress() >= 0);
        progressBar.setValue(known ? (int) Math.round(Math.max(0, details.progress()) * BAR_SCALE) : 0);
        progressBar.setToolTipText(known && details.progress() >= 0
                ? Math.round(details.progress() * 100) + " % of the route sailed" : null);
        setPlain(routeCheckValue, known ? details.routeCheck() : " ");
        routeCheckValue.setForeground(known && details.routeProblem() ? Theme.ERROR : Theme.TEXT);
        setPlain(fuelCheckValue, known ? details.fuelCheck() : " ");
        fuelCheckValue.setForeground(known && details.fuelShort() ? Theme.ERROR : Theme.TEXT);
        alertList.removeAll();
        alertTexts.clear();
        if (!known || details.alerts().isEmpty()) {
            JLabel none = new JLabel("No active alerts.");
            none.setForeground(Theme.TEXT_MUTED);
            alertList.add(none);
        } else {
            for (OperatorDetails.AlertLine alert : details.alerts()) {
                WrappedLabel line = new WrappedLabel(alert.text(), TEXT_WIDTH);
                line.setForeground(alert.critical() ? Theme.ERROR : MapStyle.WARNING_TEXT);
                line.setBorder(BorderFactory.createEmptyBorder(1, 0, 3, 0));
                line.setAlignmentX(LEFT_ALIGNMENT);
                alertList.add(line);
                alertTexts.add(alert.text());
            }
        }
    }

    private void clear() {
        vesselName.setText(" ");
        cargo.setText(" ");
        markerChip.setVisible(false);
        for (JLabel label : new JLabel[] {positionValue, updatedValue, speedValue, locationValue, vesselStatusValue,
            departureValue, statusValue, etaValue, distanceValue, remainingValue, fuelValue}) {
            label.setText("");
        }
        setPlain(routeValue, " ");
        setPlain(routeCheckValue, " ");
        setPlain(fuelCheckValue, " ");
        showFuel(null);
        fuelBar.setValue(0);
        progressBar.setValue(0);
        dockedText = null;
        dockedBox.setVisible(false);
        alertList.removeAll();
        alertTexts.clear();
    }

    /** Shows a text in a wrapping label and keeps the plain text, which the label itself only has as HTML. */
    private static void setPlain(WrappedLabel label, String text) {
        label.setPlainText(text);
        label.putClientProperty(PLAIN, text);
    }

    private static String plain(WrappedLabel label) {
        Object text = label.getClientProperty(PLAIN);
        return text == null ? "" : text.toString();
    }

    private static final String PLAIN = "fleetops.plainText";

    /** @return the vessel name line, for tests */
    String vesselName() {
        return vesselName.getText();
    }

    /** @return the voyage status line, for tests */
    String voyageStatus() {
        return statusValue.getText();
    }

    /** @return the route line, for tests */
    String route() {
        return plain(routeValue);
    }

    /** @return the "Still to go" line, for tests */
    String remaining() {
        return remainingValue.getText();
    }

    /** @return the progress bar, for tests */
    JProgressBar progressBar() {
        return progressBar;
    }

    /** @return the route check line, for tests */
    String routeCheck() {
        return plain(routeCheckValue);
    }

    /**
     * Shows the fuel reserve and the range of the fuel above it (FR-33, FR-34), from {@code FuelService}.
     *
     * @param facts the numbers, or {@code null} while they are not known
     */
    public void showFuel(FuelFacts facts) {
        reserveValue.setText(facts == null ? "not available" : facts.reserve());
        rangeValue.setText(facts == null ? "not available" : facts.range());
        rangeValue.setForeground(facts != null && facts.belowReserve() ? Theme.ERROR : Theme.TEXT);
    }

    /** @return the reserve line, for tests */
    String reserve() {
        return reserveValue.getText();
    }

    /** @return the range line, for tests */
    String range() {
        return rangeValue.getText();
    }

    /** @return the fuel check line, for tests */
    String fuelCheck() {
        return plain(fuelCheckValue);
    }

    /** @return the texts of the alerts shown, for tests */
    List<String> alertTexts() {
        return List.copyOf(alertTexts);
    }

    /** @return the marker chip, for tests */
    JLabel markerChip() {
        return markerChip;
    }

    /** @return the destination, as part of the route line, for tests */
    String destination() {
        String route = plain(routeValue);
        int arrow = route.indexOf("→ ");
        return arrow < 0 ? route : route.substring(arrow + 2);
    }

    /** @return the location line, for tests */
    String locationText() {
        return locationValue.getText();
    }

    /** @return the text of the blue docked box, or {@code null} while it is hidden, for tests */
    String dockedText() {
        return dockedBox.isVisible() ? dockedText : null;
    }

    /** @return the fuel line, for tests */
    String fuel() {
        return fuelValue.getText();
    }

    /** @return the fuel bar, for tests */
    JProgressBar fuelBar() {
        return fuelBar;
    }

    /** @return the voyage status label, to check its colour in tests */
    JLabel statusLabel() {
        return statusValue;
    }
}
