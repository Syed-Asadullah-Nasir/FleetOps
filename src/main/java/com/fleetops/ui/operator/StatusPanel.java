package com.fleetops.ui.operator;

import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapStyle;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;

/**
 * The "Assigned vessel" card of the Operator screen (FR-51, FR-55): the vessel, its position, speed, heading,
 * destination, voyage status, estimated arrival and fuel, and where it is ("At sea", "At port ..."), with the
 * blue sentence that says why it is docked, as the Dispatcher sees it. It only shows an {@link OperatorStatus};
 * it loads nothing.
 */
public class StatusPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int WIDTH = 360;
    private static final Color DOCKED_BACKGROUND = new Color(0xE8, 0xF1, 0xFB);
    private static final int BAR_SCALE = 1000;

    private final JLabel title = new JLabel("Assigned vessel");
    private final JLabel vesselName = new JLabel(" ");
    private final JLabel cargo = new JLabel(" ");
    private final JLabel positionValue = new JLabel();
    private final JLabel speedValue = new JLabel();
    private final JLabel headingValue = new JLabel();
    private final JLabel destinationValue = new JLabel();
    private final JLabel statusValue = new JLabel();
    private final JLabel etaValue = new JLabel();
    private final JLabel locationValue = new JLabel();
    private final JLabel stateValue = new JLabel();
    private final JProgressBar fuelBar = new JProgressBar(0, BAR_SCALE);
    private final JLabel fuelValue = new JLabel();
    private final WrappedLabel dockedLabel = new WrappedLabel(" ", WIDTH - 40);
    private final JPanel dockedBox = new JPanel(new BorderLayout());
    private String dockedText;

    /** Creates the card, empty. Called on the Swing thread. */
    public StatusPanel() {
        super(new BorderLayout(0, 6));
        setBackground(Theme.SURFACE);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 14, 10, 14)));
        title.setFont(Theme.font(Font.BOLD, 17));
        title.setForeground(Theme.PRIMARY);
        vesselName.setFont(Theme.font(Font.BOLD, 18));
        cargo.setForeground(Theme.TEXT_MUTED);

        JPanel head = new JPanel();
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.setOpaque(false);
        title.setAlignmentX(LEFT_ALIGNMENT);
        vesselName.setAlignmentX(LEFT_ALIGNMENT);
        cargo.setAlignmentX(LEFT_ALIGNMENT);
        head.add(title);
        head.add(Box.createVerticalStrut(4));
        head.add(vesselName);
        head.add(cargo);

        fuelBar.setStringPainted(false);
        fuelBar.setPreferredSize(new java.awt.Dimension(120, 14));
        JPanel fuelRow = new JPanel(new BorderLayout(8, 0));
        fuelRow.setOpaque(false);
        fuelRow.add(fuelBar, BorderLayout.CENTER);
        fuelRow.add(fuelValue, BorderLayout.EAST);

        UiKit.Form form = new UiKit.Form()
                .add("Position", positionValue)
                .add("Speed", speedValue)
                .add("Heading", headingValue)
                .add("Location", locationValue)
                .add("Destination", destinationValue)
                .add("Voyage status", statusValue)
                .add("Estimated arrival", etaValue)
                .add("Marker", stateValue)
                .add("Fuel", fuelRow);
        form.setAlignmentX(LEFT_ALIGNMENT);

        dockedLabel.setForeground(Theme.TEXT);
        dockedBox.setBackground(DOCKED_BACKGROUND);
        dockedBox.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.PRIMARY, 2),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        dockedBox.add(dockedLabel, BorderLayout.CENTER);
        dockedBox.setVisible(false);

        JPanel body = new JPanel(new BorderLayout(0, 6));
        body.setOpaque(false);
        body.add(form, BorderLayout.NORTH);
        body.add(dockedBox, BorderLayout.CENTER);
        add(head, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
    }

    /**
     * Shows the status of the operator's vessel.
     *
     * @param status the texts, or {@code null} to clear the card
     */
    public void show(OperatorStatus status) {
        if (status == null) {
            vesselName.setText(" ");
            cargo.setText(" ");
            for (JLabel label : new JLabel[] {positionValue, speedValue, headingValue, destinationValue, statusValue,
                etaValue, locationValue, stateValue, fuelValue}) {
                label.setText("");
            }
            fuelBar.setValue(0);
            dockedText = null;
            dockedBox.setVisible(false);
            return;
        }
        vesselName.setText(status.title());
        cargo.setText(status.cargo());
        positionValue.setText(status.position());
        speedValue.setText(status.speed());
        headingValue.setText(status.heading());
        destinationValue.setText(status.destination());
        statusValue.setText(status.voyageStatus());
        statusValue.setForeground(status.voyageProblem() ? Theme.ERROR : Theme.TEXT);
        etaValue.setText(status.eta());
        locationValue.setText(status.location());
        locationValue.setForeground(status.locationWarns() ? MapStyle.WARNING_TEXT : Theme.TEXT);
        stateValue.setText(status.state());
        fuelValue.setText(status.fuel());
        fuelValue.setForeground(status.fuelLow() ? MapStyle.WARNING_TEXT : Theme.TEXT);
        fuelBar.setVisible(status.fuelFraction() >= 0);
        fuelBar.setValue((int) Math.round(Math.max(0, status.fuelFraction()) * BAR_SCALE));
        fuelBar.setForeground(status.fuelLow() ? MapStyle.VESSEL_LOW_FUEL : MapStyle.VESSEL_NORMAL);
        dockedText = status.docked();
        dockedLabel.setPlainText(dockedText == null ? " " : dockedText);
        dockedBox.setVisible(dockedText != null);
        revalidate();
        repaint();
    }

    /** @return the vessel name line, for tests */
    String vesselName() {
        return vesselName.getText();
    }

    /** @return the voyage status line, for tests */
    String voyageStatus() {
        return statusValue.getText();
    }

    /** @return the destination line, for tests */
    String destination() {
        return destinationValue.getText();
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
