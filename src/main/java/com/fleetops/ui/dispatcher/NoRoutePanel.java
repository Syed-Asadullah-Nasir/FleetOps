package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Voyage;
import com.fleetops.service.voyage.DiversionCategory;
import com.fleetops.service.voyage.DiversionOption;
import com.fleetops.service.voyage.DiversionRecommendation;
import com.fleetops.service.voyage.DiversionRecommendation.Situation;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.map.MapFormat;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * The "No route available" box of the voyage planner (FR-26 to FR-29, FR-68, FR-69, FR-75, FR-79, and the
 * approved extension FR-90). It shows the cause and the options from
 * {@link VoyageService#recommendDiversion(int)}: each with its category (Recommended, Available, Needs override
 * shown as Dangerous, Hold), total distance, distance inside restricted areas and the fuel needed against the
 * fuel on board and the reserve, plus the fuel range. Nothing changes until the Dispatcher confirms an option;
 * an option that needs an override asks for the written reason first (FR-29). A vessel inside a restricted
 * area whose exit route reaches the destination is offered the exit route (FR-68).
 *
 * <p>The options are worked out in the background (NFR-01, NFR-03) and only again when the voyage changed.
 * Every rule is the service's; this panel only shows the options and passes the choice on (NFR-11).
 */
public class NoRoutePanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int WIDTH = 460;
    private static final String NO_ROUTE_TITLE = "NO ROUTE AVAILABLE";
    private static final String AT_PORT_TITLE = "VESSEL ALREADY AT PORT";
    private static final Color AT_PORT_BACKGROUND = new Color(0xE8, 0xF0, 0xFB);

    private final transient VoyageService voyages;
    private final transient IntConsumer onChanged;
    /** The cause label. */
    private final WrappedLabel causeLabel = new WrappedLabel(" ", WIDTH - 30);
    /** The message label. */
    private final WrappedLabel messageLabel = new WrappedLabel(" ", WIDTH - 30);
    /** The range label. */
    private final WrappedLabel rangeLabel = new WrappedLabel(" ", WIDTH - 30);
    /** The assistance label. */
    private final WrappedLabel assistanceLabel = new WrappedLabel(" ", WIDTH - 30);
    /** The diversion options shown in the table. */
    private final RowTableModel<DiversionOption> model;
    /** The option table. */
    private final JTable optionTable;
    /** The reason label. */
    private final WrappedLabel reasonLabel = new WrappedLabel(" ", WIDTH - 30);
    /** The "Confirm option" button. */
    private final JButton confirmButton = UiKit.primary("Confirm option");
    /** The "Dispatcher override... (reason required)" button. */
    private final JButton overrideButton = UiKit.danger("Dispatcher override... (reason required)");
    /** The "Request exit route" button. */
    private final JButton exitButton = UiKit.primary("Request exit route");
    /** The "Recalculate route" button. */
    private final JButton recalculateButton = UiKit.primary("Recalculate route");
    /** The "Work out again" button. */
    private final JButton refreshButton = UiKit.secondary("Work out again");
    /** The scroll pane. */
    private final JScrollPane scroll;
    /** Shows the title. */
    private final JLabel title = new JLabel(NO_ROUTE_TITLE);
    /** The box. */
    private final JPanel box = new JPanel();
    /** The option rows. */
    private final java.util.List<JComponent> optionRows = new java.util.ArrayList<>();
    /** Whether at destination. */
    private boolean atDestination;
    private transient Voyage voyage;
    private transient DiversionRecommendation recommendation;
    /** The loaded key. */
    private String loadedKey;

    /**
     * Creates the panel. Called on the Swing thread.
     *
     * @param voyages the voyage service
     * @param onChanged receives the id of the voyage after an option was confirmed
     */
    public NoRoutePanel(VoyageService voyages, IntConsumer onChanged) {
        super(new BorderLayout());
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        this.onChanged = Objects.requireNonNull(onChanged, "onChanged");
        setOpaque(false);
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Category", o -> DispatcherText.category(o.category())),
                new RowTableModel.Column<>("Option", DispatcherText::option),
                new RowTableModel.Column<>("Total", o -> MapFormat.distance(o.totalNm())),
                new RowTableModel.Column<>("In zones", o -> MapFormat.distance(o.insideZonesNm())),
                new RowTableModel.Column<>("Fuel", o -> DispatcherText.fuelNeeded(o.fuel())),
                new RowTableModel.Column<>("Check", o -> DispatcherText.fuelShortVerdict(o.fuel()))));
        optionTable = new JTable(model);
        optionTable.setAutoCreateRowSorter(false);
        int[] widths = {125, 140, 55, 60, 50, 55};
        for (int i = 0; i < widths.length; i++) {
            optionTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        optionTable.getColumnModel().getColumn(0).setCellRenderer(new CategoryRenderer());
        optionTable.getSelectionModel().addListSelectionListener(e -> showReason());

        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        title.setOpaque(true);
        title.setForeground(Color.WHITE);
        title.setFont(Theme.font(Font.BOLD, 15));
        title.setBorder(new EmptyBorder(8, 12, 8, 12));
        title.setMaximumSize(new Dimension(Integer.MAX_VALUE, title.getPreferredSize().height));
        rangeLabel.setForeground(Theme.TEXT_MUTED);
        assistanceLabel.setForeground(Theme.ERROR);
        assistanceLabel.setFont(Theme.font(Font.BOLD, Theme.FONT_SIZE));
        reasonLabel.setForeground(Theme.TEXT_MUTED);
        scroll = UiKit.scroll(optionTable);
        optionTable.setAutoCreateRowSorter(false);
        optionTable.setRowSorter(null);
        scroll.setPreferredSize(new Dimension(WIDTH, 150));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.setOpaque(false);
        buttons.add(confirmButton);
        buttons.add(exitButton);
        buttons.add(recalculateButton);
        buttons.add(refreshButton);
        JPanel overrideRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        overrideRow.setOpaque(false);
        overrideRow.add(overrideButton);

        box.add(title);
        JComponent causeRow = padded(causeLabel);
        JComponent messageRow = padded(messageLabel);
        box.add(causeRow);
        box.add(messageRow);
        for (JComponent c : List.<JComponent>of(padded(rangeLabel), padded(assistanceLabel),
                padded(UiKit.subheading("Dispatcher options")), padded(scroll), padded(reasonLabel), padded(buttons),
                padded(overrideRow))) {
            box.add(c);
            optionRows.add(c);
        }
        styleFor(false);
        add(box, BorderLayout.CENTER);

        confirmButton.addActionListener(e -> confirmSelected());
        overrideButton.addActionListener(e -> onOverride());
        exitButton.addActionListener(e -> requestExitRoute());
        recalculateButton.addActionListener(e -> recalculate());
        refreshButton.addActionListener(e -> load(true));
        showRecommendation(null);
    }

    private static JComponent padded(JComponent c) {
        JPanel row = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            /** Never taller than the content, which grows when a wrapped text gets longer. */
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(6, 12, 0, 12));
        row.add(c, BorderLayout.CENTER);
        row.setAlignmentX(LEFT_ALIGNMENT);
        return row;
    }

    /**
     * Shows the box for a voyage without a route and works out its options when the voyage changed.
     *
     * @param shown the voyage, with route status No route
     * @param routeMessage the last route message of the voyage (the cause, FR-75), or {@code null}
     */
    public void show(Voyage shown, String routeMessage) {
        this.voyage = Objects.requireNonNull(shown, "shown");
        boolean hasCause = routeMessage != null && !routeMessage.isBlank();
        causeLabel.setPlainText(hasCause ? routeMessage : " ");
        causeLabel.getParent().setVisible(hasCause);
        load(false);
    }

    private void load(boolean force) {
        String key = voyage.getVoyageId() + "/" + voyage.getVersion();
        if (!force && key.equals(loadedKey)) {
            return;
        }
        loadedKey = key;
        int voyageId = voyage.getVoyageId();
        showRecommendation(null);
        messageLabel.setPlainText("Working out the options...");
        UiKit.run(this, () -> voyages.recommendDiversion(voyageId), result -> {
            if (voyage != null && voyage.getVoyageId() == voyageId) {
                showRecommendation(result);
            }
        });
    }

    private void showRecommendation(DiversionRecommendation result) {
        recommendation = result;
        model.setRows(result == null ? List.of() : result.options());
        fitTableToRows();
        messageLabel.setPlainText(result == null ? " " : result.message());
        String onBoard = result == null || result.options().isEmpty() ? ""
                : DispatcherText.fuelOnBoard(result.options().get(0).fuel()) + " ";
        rangeLabel.setPlainText(result == null ? " " : onBoard + DispatcherText.fuelRange(result.fuelRangeNm()));
        boolean noFuelOption = result != null && DispatcherText.noOptionWithinFuelRange(result);
        assistanceLabel.setPlainText(noFuelOption ? DispatcherText.ASK_FOR_ASSISTANCE : " ");
        assistanceLabel.setVisible(noFuelOption);
        Situation situation = result == null ? null : result.situation();
        styleFor(situation == Situation.AT_DESTINATION);
        boolean anyOption = result != null && !result.options().isEmpty();
        if (situation != Situation.AT_DESTINATION && optionRows.size() >= 5) {
            // the heading, the table and the reason only when there are options to choose from
            optionRows.get(2).setVisible(anyOption || result == null);
            optionRows.get(3).setVisible(anyOption || result == null);
            optionRows.get(4).setVisible(anyOption);
        }
        exitButton.setVisible(situation == Situation.EXIT_ROUTE_EXISTS);
        recalculateButton.setVisible(situation == Situation.ROUTE_EXISTS);
        confirmButton.setVisible(result != null && !result.options().isEmpty());
        confirmButton.setEnabled(result != null && !result.options().isEmpty());
        overrideButton.setEnabled(result != null);
        refreshButton.setEnabled(result != null);
        if (result != null && !result.options().isEmpty()) {
            optionTable.setRowSelectionInterval(0, 0);
        }
        showReason();
        revalidate();
        repaint();
    }

    /**
     * Switches between the red "No route available" box and the neutral "Vessel already at port" box, which
     * shows only the message: there is nothing to divert to when the vessel is already at its destination.
     */
    private void styleFor(boolean alreadyThere) {
        atDestination = alreadyThere;
        title.setText(alreadyThere ? AT_PORT_TITLE : NO_ROUTE_TITLE);
        title.setBackground(alreadyThere ? Theme.PRIMARY : Theme.ERROR);
        box.setBackground(alreadyThere ? AT_PORT_BACKGROUND : Theme.ERROR_BACKGROUND);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(alreadyThere ? Theme.PRIMARY : Theme.ERROR, 2), new EmptyBorder(0, 0, 10, 0)));
        optionRows.forEach(row -> row.setVisible(!alreadyThere));
        if (alreadyThere && causeLabel.getParent() != null) {
            causeLabel.getParent().setVisible(false);
        }
    }

    /** @return whether the box says the vessel is already at its destination, for tests */
    boolean showsAlreadyAtPort() {
        return atDestination;
    }

    /** @return the title of the box, for tests */
    String titleText() {
        return title.getText();
    }

    /**
     * Makes the option table as tall as its rows, so every option, including the exit row and Hold at the end,
     * is visible without scrolling inside the table (the planner column scrolls instead).
     */
    private void fitTableToRows() {
        int rows = Math.max(3, model.getRowCount());
        int header = optionTable.getTableHeader().getPreferredSize().height;
        scroll.setPreferredSize(new Dimension(WIDTH, header + rows * optionTable.getRowHeight() + 4));
        scroll.revalidate();
    }

    /** @return the height of the visible part of the option table, for tests */
    int visibleTableHeight() {
        return scroll.getPreferredSize().height - optionTable.getTableHeader().getPreferredSize().height;
    }

    private void showReason() {
        DiversionOption option = selectedOption();
        if (option == null) {
            reasonLabel.setPlainText(" ");
            return;
        }
        String text = option.reason() + " Fuel: " + DispatcherText.fuelNeeded(option.fuel()) + " needed, "
                + DispatcherText.fuelVerdict(option.fuel()) + ".";
        if (needsReason(option)) {
            text += " Confirming asks for a written override reason (FR-29).";
        }
        reasonLabel.setPlainText(text);
    }

    private DiversionOption selectedOption() {
        int row = optionTable.getSelectedRow();
        return row < 0 ? null : model.rowAt(row);
    }

    private static boolean needsReason(DiversionOption option) {
        return option.overrideRequired() || option.category() == DiversionCategory.NEEDS_OVERRIDE;
    }

    /** Confirms the selected option (FR-27, FR-28): divert, hold, or exit and hold. */
    public void confirmSelected() {
        DiversionOption option = selectedOption();
        if (option == null || voyage == null) {
            return;
        }
        String reason = null;
        if (needsReason(option)) {
            Optional<String> typed = ReasonDialog.ask(this, DispatcherText.option(option) + " needs an override",
                    option.reason() + " Please write why you choose it. The reason, your name and the time are recorded.");
            if (typed.isEmpty()) {
                return;
            }
            reason = typed.get();
        } else if (!UiKit.confirm(this, DispatcherText.option(option) + " for " + DispatcherText.title(voyage) + "?",
                DispatcherText.option(option))) {
            return;
        }
        int voyageId = voyage.getVoyageId();
        int version = voyage.getVersion();
        String why = reason;
        change(() -> {
            switch (option.kind()) {
                case PORT -> voyages.divert(voyageId, version, option.port().getPortId(), why);
                case EXIT_AND_HOLD -> voyages.exitAndHold(voyageId, version, why);
                case HOLD_HERE, STAY_AT_PORT -> voyages.hold(voyageId, version);
                case REQUEST_EXIT_ROUTE -> voyages.requestExitRoute(voyageId, version);
                case PROCEED_THROUGH -> voyages.overrideRoute(voyageId, version, why);
            }
        });
    }

    /** Overrides "No route available" with a written reason (FR-29). */
    public void onOverride() {
        if (voyage == null) {
            return;
        }
        Optional<String> reason = ReasonDialog.ask(this, "Dispatcher override",
                "The route will ignore the active restricted areas and the voyage is marked Overridden. Please write "
                        + "why. The reason, your name and the time are recorded.");
        if (reason.isEmpty()) {
            return;
        }
        int voyageId = voyage.getVoyageId();
        int version = voyage.getVersion();
        change(() -> voyages.overrideRoute(voyageId, version, reason.get()));
    }

    private void requestExitRoute() {
        int voyageId = voyage.getVoyageId();
        int version = voyage.getVersion();
        change(() -> voyages.requestExitRoute(voyageId, version));
    }

    private void recalculate() {
        int voyageId = voyage.getVoyageId();
        int version = voyage.getVersion();
        change(() -> voyages.recalculate(voyageId, version));
    }

    /**
     * Runs a change of the voyage shown in the background. If someone else changed the voyage since this copy
     * was loaded, it says so and reloads the voyage instead of overwriting the change (FR-83).
     */
    private void change(Runnable work) {
        int voyageId = voyage.getVoyageId();
        RecordAction.run(this, "voyage", work, () -> onChanged.accept(voyageId), () -> onChanged.accept(voyageId),
                () -> { });
    }

    /** @return the recommendation shown, or {@code null} while it loads, for tests */
    DiversionRecommendation recommendation() {
        return recommendation;
    }

    /** @return the option table, for tests */
    JTable optionTable() {
        return optionTable;
    }

    /** @return the text of the assistance advice, for tests */
    String assistanceText() {
        return assistanceLabel.isVisible() ? DispatcherText.ASK_FOR_ASSISTANCE : "";
    }

    /** @return whether the exit route button is offered, for tests */
    boolean exitRouteOffered() {
        return exitButton.isVisible();
    }

    /** Colours the categories: Recommended green, Dangerous red. */
    private static final class CategoryRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus,
                int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            c.setFont(c.getFont().deriveFont(Font.BOLD));
            if (!selected) {
                c.setForeground(switch (String.valueOf(value)) {
                    case "Recommended" -> new Color(0x2E, 0x7D, 0x32);
                    case "Dangerous" -> Theme.ERROR;
                    case "Hold" -> Theme.TEXT_MUTED;
                    default -> Theme.PRIMARY;
                });
            }
            return c;
        }
    }
}
