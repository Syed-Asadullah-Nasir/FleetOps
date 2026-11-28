package com.fleetops.ui.common;

import com.fleetops.exception.ValidationException;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;

/**
 * Small building blocks shared by the role screens: buttons, headings, form rows, tables, the
 * confirmation dialog, number fields and background calls. It holds no business rule; every check is done
 * by the services, and their messages are shown as they are (NFR-06).
 */
public final class UiKit {

    /** Width of the text in dialogs and hints. */
    public static final int TEXT_WIDTH = 380;

    private static final String TITLE = "FleetOps";

    private UiKit() {
    }

    /**
     * Runs a service call off the Swing thread (NFR-03). An error is logged if unexpected and shown as a
     * plain message (NFR-28).
     *
     * @param <T> the result type
     * @param owner the component the error dialog belongs to
     * @param work the service call
     * @param onSuccess receives the result on the Swing thread
     */
    public static <T> void run(Component owner, Supplier<T> work, Consumer<T> onSuccess) {
        run(owner, work, onSuccess, () -> { });
    }

    /**
     * Runs a service call off the Swing thread, and runs {@code always} on the Swing thread afterwards, also
     * after an error (for example to unlock a button).
     *
     * @param <T> the result type
     * @param owner the component the error dialog belongs to
     * @param work the service call
     * @param onSuccess receives the result on the Swing thread
     * @param always runs after success or error
     */
    public static <T> void run(Component owner, Supplier<T> work, Consumer<T> onSuccess, Runnable always) {
        Background.run(work, result -> {
            always.run();
            onSuccess.accept(result);
        }, error -> {
            always.run();
            ErrorDialogs.show(owner, error);
        });
    }

    /**
     * Runs a service call that returns nothing.
     *
     * @param owner the component the error dialog belongs to
     * @param work the service call
     * @param onSuccess runs on the Swing thread when the call succeeded
     */
    public static void call(Component owner, Runnable work, Runnable onSuccess) {
        run(owner, () -> {
            work.run();
            return Boolean.TRUE;
        }, done -> onSuccess.run());
    }

    /**
     * Returns a filled button for the main action of a panel.
     *
     * @param text the text of the button
     * @return a filled button for the main action of a panel
     */
    public static JButton primary(String text) {
        JButton button = new JButton(text);
        button.setBackground(Theme.PRIMARY);
        button.setForeground(Color.WHITE);
        button.setFont(Theme.font(Font.BOLD, Theme.FONT_SIZE));
        return button;
    }

    /**
     * Returns a plain button.
     *
     * @param text the text of the button
     * @return a plain button
     */
    public static JButton secondary(String text) {
        JButton button = new JButton(text);
        button.setForeground(Theme.PRIMARY);
        return button;
    }

    /**
     * Returns a button for an action that removes or switches something off.
     *
     * @param text the text of the button
     * @return a button for an action that removes or switches something off
     */
    public static JButton danger(String text) {
        JButton button = new JButton(text);
        button.setForeground(Theme.ERROR);
        return button;
    }

    /**
     * Returns a section heading as in the mockups.
     *
     * @param text the text of the heading
     * @return a section heading as in the mockups
     */
    public static JLabel heading(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.BOLD, 17));
        label.setForeground(Theme.PRIMARY);
        return label;
    }

    /**
     * Returns a small heading inside a section.
     *
     * @param text the text of the heading
     * @return a small heading inside a section
     */
    public static JLabel subheading(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.BOLD, 14));
        label.setForeground(Theme.PRIMARY);
        return label;
    }

    /**
     * Returns a muted hint that wraps at {@code width}.
     *
     * @param text the text of the hint
     * @param width the width in pixels at which the text wraps
     * @return a muted hint that wraps at {@code width}
     */
    public static WrappedLabel hint(String text, int width) {
        WrappedLabel label = new WrappedLabel(text, width);
        label.setForeground(Theme.TEXT_MUTED);
        return label;
    }

    /**
     * Returns the white card with a border that holds a tab's controls.
     *
     * @return the white card with a border that holds a tab's controls
     */
    public static JPanel card() {
        JPanel card = new JPanel();
        card.setBackground(Theme.SURFACE);
        card.setBorder(new CompoundBorder(new LineBorder(Theme.BORDER), new EmptyBorder(14, 16, 14, 16)));
        return card;
    }

    /**
     * Returns a table for a list, one row selectable at a time, in a scroll pane.
     *
     * @param table the table to put in the scroll pane
     * @return a table for a list, one row selectable at a time, in a scroll pane
     */
    public static JScrollPane scroll(JTable table) {
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setRowHeight(26);
        table.setAutoCreateRowSorter(true);
        table.getTableHeader().setReorderingAllowed(false);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        return scroll;
    }

    /**
     * Returns the row selected in a table that uses a {@link RowTableModel}, taking sorting into account.
     *
     * @param <T> the row type
     * @param table the table
     * @param model its model
     * @return the selected row, or {@code null}
     */
    public static <T> T selected(JTable table, RowTableModel<T> model) {
        int view = table.getSelectedRow();
        return view < 0 ? null : model.rowAt(table.convertRowIndexToModel(view));
    }

    /**
     * Puts a tab's left column in a vertical scroll pane whose content always has the width of the pane, so
     * nothing is cut off at the right edge when the vertical scroll bar appears.
     *
     * @param content the column
     * @param width the width of the column
     * @return the scroll pane
     */
    public static JScrollPane column(JComponent content, int width) {
        JPanel track = new TrackingPanel();
        track.add(content, java.awt.BorderLayout.CENTER);
        JScrollPane scroll = new JScrollPane(track, javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        scroll.setPreferredSize(new java.awt.Dimension(width + scroll.getVerticalScrollBar().getPreferredSize().width, 10));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    /** A panel that follows the width of the viewport it is shown in. */
    private static final class TrackingPanel extends JPanel implements javax.swing.Scrollable {

        private static final long serialVersionUID = 1L;

        TrackingPanel() {
            super(new java.awt.BorderLayout());
            setOpaque(false);
        }

        @Override
        public java.awt.Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return visible.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        /** Fills the viewport when the column is shorter than it, so no empty area shows below the card. */
        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof javax.swing.JViewport viewport
                    && viewport.getHeight() > getPreferredSize().height;
        }
    }

    /** A form of label and field rows in two columns. */
    public static final class Form extends JPanel {

        private static final long serialVersionUID = 1L;
        /** The row. */
        private int row;

        /** Creates an empty, transparent form; rows are added from the top. */
        public Form() {
            super(new GridBagLayout());
            setOpaque(false);
        }

        /** Never taller than needed, so a box layout does not stretch the rows apart. */
        @Override
        public java.awt.Dimension getMaximumSize() {
            return new java.awt.Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        /**
         * Adds a row with a label and a field.
         *
         * @param label the label text
         * @param field the field
         * @return this form
         */
        public Form add(String label, JComponent field) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = row;
            c.anchor = GridBagConstraints.LINE_START;
            c.insets = new Insets(3, 0, 3, 10);
            JLabel text = new JLabel(label);
            text.setForeground(Theme.TEXT_MUTED);
            text.setLabelFor(field);
            super.add(text, c);
            c.gridx = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(3, 0, 3, 0);
            super.add(field, c);
            row++;
            return this;
        }

        /**
         * Adds a component across both columns.
         *
         * @param component the component
         * @return this form
         */
        public Form wide(JComponent component) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = row++;
            c.gridwidth = 2;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(4, 0, 4, 0);
            super.add(component, c);
            return this;
        }
    }

    /**
     * Asks a yes or no question.
     *
     * @param owner the component the dialog belongs to
     * @param message the question in plain words
     * @param yes the text of the button that goes ahead
     * @return {@code true} if the user chose {@code yes}
     */
    public static boolean confirm(Component owner, String message, String yes) {
        Object[] options = {yes, "Cancel"};
        int answer = JOptionPane.showOptionDialog(owner, new WrappedLabel(message, TEXT_WIDTH), TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        return answer == 0;
    }

    /**
     * Shows a short information message.
     *
     * @param owner the component the dialog belongs to
     * @param message the message
     */
    public static void info(Component owner, String message) {
        JOptionPane.showMessageDialog(owner, new WrappedLabel(message, TEXT_WIDTH), TITLE, JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Reads a number typed by the user. The range is checked by the service; this only makes sure it is a number.
     *
     * @param text the typed text; a comma is accepted as the decimal sign
     * @param label what the field is, for the message, for example "The speed"
     * @return the number
     * @throws ValidationException if the text is empty or not a number
     */
    public static double number(String text, String label) {
        Double value = optionalNumber(text, label);
        if (value == null) {
            throw new ValidationException(label, label + " is required.");
        }
        return value;
    }

    /**
     * Reads a number that may be left empty.
     *
     * @param text the typed text
     * @param label what the field is, for the message
     * @return the number, or {@code null} if the field is empty
     * @throws ValidationException if the text is not a number
     */
    public static Double optionalNumber(String text, String label) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            double value = Double.parseDouble(text.trim().replace(',', '.'));
            if (!Double.isFinite(value)) {
                throw new NumberFormatException(text);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new ValidationException(label, label + " must be a number, for example 12.5.");
        }
    }

    /**
     * Formats a number for a field without needless zeros.
     *
     * @param value the number, or {@code null}
     * @return for example {@code 12.5}, or an empty text for {@code null}
     */
    public static String plain(Double value) {
        if (value == null || !Double.isFinite(value)) {
            return "";
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /**
     * Formats a number with one decimal for a table.
     *
     * @param value the number, or {@code null}
     * @return for example {@code 12.5}, or an empty text for {@code null}
     */
    public static String oneDecimal(Double value) {
        return value == null ? "" : String.format(Locale.ROOT, "%.1f", value);
    }
}
