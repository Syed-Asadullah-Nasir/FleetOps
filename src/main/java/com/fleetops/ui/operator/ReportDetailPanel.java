package com.fleetops.ui.operator;

import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import com.fleetops.ui.dispatcher.CaseRow;
import com.fleetops.ui.dispatcher.IncidentText;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/**
 * The details of the report selected in "My reports" (FR-51), below the table: on the left its type, severity,
 * status, when it was submitted and closed, and the incident a help request belongs to; on the right what was
 * reported and the Dispatcher's whole response, which the table can only show cut. It only shows a {@link CaseRow};
 * it loads nothing.
 */
public class ReportDetailPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int TEXT_WIDTH = 380;
    private static final Color RESPONSE_BACKGROUND = new Color(0xEE, 0xF4, 0xFC);
    private static final String PLAIN = "fleetops.plainText";
    private static final String EMPTY_CARD = "empty";
    private static final String DETAIL_CARD = "detail";
    static final String NOTHING_SELECTED = "Select a report to see its details and the Dispatcher's response.";

    /** The cards. */
    private final CardLayout cards = new CardLayout();
    /** The stack. */
    private final JPanel stack = new JPanel(cards);
    /** Shows the title. */
    private final JLabel title = UiKit.subheading(" ");
    /** The type label. */
    private final JLabel typeValue = new JLabel();
    /** The severity label. */
    private final JLabel severityValue = new JLabel();
    /** The status label. */
    private final JLabel statusValue = new JLabel();
    /** The submitted label. */
    private final JLabel submittedValue = new JLabel();
    /** The closed label. */
    private final JLabel closedValue = new JLabel();
    /** The related label. */
    private final JLabel relatedValue = new JLabel();
    /** The description label. */
    private final WrappedLabel descriptionValue = new WrappedLabel(" ", TEXT_WIDTH);
    /** The response label. */
    private final WrappedLabel responseValue = new WrappedLabel(" ", TEXT_WIDTH - 20);
    /** Whether showing detail. */
    private boolean showingDetail;

    /** Creates the panel, showing nothing. Called on the Swing thread. */
    public ReportDetailPanel() {
        super(new BorderLayout());
        setBackground(Theme.SURFACE);

        UiKit.Form facts = new UiKit.Form()
                .add("Type", typeValue)
                .add("Severity", severityValue)
                .add("Status", statusValue)
                .add("Submitted", submittedValue)
                .add("Closed", closedValue)
                .add("Related incident", relatedValue);
        JPanel factsHolder = new JPanel(new BorderLayout());
        factsHolder.setOpaque(false);
        factsHolder.add(facts, BorderLayout.NORTH);
        factsHolder.setPreferredSize(new Dimension(230, 10));

        JPanel texts = new JPanel();
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.setOpaque(false);
        JLabel descriptionHeading = muted("What was reported");
        JLabel responseHeading = muted("Dispatcher's response");
        JPanel responseBox = new JPanel(new BorderLayout());
        responseBox.setBackground(RESPONSE_BACKGROUND);
        responseBox.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        responseBox.add(responseValue, BorderLayout.CENTER);
        for (JComponent part : new JComponent[] {descriptionHeading, descriptionValue, responseHeading, responseBox}) {
            part.setAlignmentX(LEFT_ALIGNMENT);
        }
        texts.add(descriptionHeading);
        texts.add(descriptionValue);
        texts.add(Box.createVerticalStrut(8));
        texts.add(responseHeading);
        texts.add(Box.createVerticalStrut(2));
        texts.add(responseBox);

        JPanel detail = new JPanel(new BorderLayout(14, 4));
        detail.setBackground(Theme.SURFACE);
        detail.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));
        detail.add(title, BorderLayout.NORTH);
        detail.add(factsHolder, BorderLayout.WEST);
        detail.add(texts, BorderLayout.CENTER);
        JScrollPane scroll = new JScrollPane(detail, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        WrappedLabel empty = new WrappedLabel(NOTHING_SELECTED, TEXT_WIDTH);
        empty.setForeground(Theme.TEXT_MUTED);
        JPanel emptyCard = new JPanel(new BorderLayout());
        emptyCard.setBackground(Theme.SURFACE);
        emptyCard.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(8, 4, 8, 4)));
        emptyCard.add(empty, BorderLayout.NORTH);

        stack.add(emptyCard, EMPTY_CARD);
        stack.add(scroll, DETAIL_CARD);
        add(stack, BorderLayout.CENTER);
        setMinimumSize(new Dimension(200, 60));
        show(null);
    }

    private static JLabel muted(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(Theme.TEXT_MUTED);
        return label;
    }

    /**
     * Shows a report, or the hint when none is selected.
     *
     * @param row the selected report, or {@code null}
     */
    public void show(CaseRow row) {
        showingDetail = row != null;
        cards.show(stack, showingDetail ? DETAIL_CARD : EMPTY_CARD);
        if (!showingDetail) {
            return;
        }
        title.setText(OperatorText.reportId(row) + " · " + OperatorText.type(row));
        typeValue.setText(row.kind().label());
        severityValue.setText(IncidentText.severity(row));
        statusValue.setText("● " + OperatorText.status(row.status()));
        statusValue.setForeground(MyReportsPanel.colour(row.status()));
        submittedValue.setText(OperatorText.submitted(row.created()));
        closedValue.setText(OperatorText.closed(row));
        relatedValue.setText(OperatorText.relatedIncident(row));
        setPlain(descriptionValue, OperatorText.description(row));
        setPlain(responseValue, OperatorText.response(row));
        revalidate();
        repaint();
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

    /** @return the title, or {@code null} while nothing is selected, for tests */
    String titleText() {
        return showingDetail ? title.getText() : null;
    }

    /** @return the description, for tests */
    String descriptionText() {
        return plain(descriptionValue);
    }

    /** @return the response, for tests */
    String responseText() {
        return plain(responseValue);
    }

    /** @return the related incident, for tests */
    String relatedText() {
        return relatedValue.getText();
    }

    /** @return whether the hint for no selection is shown, for tests */
    boolean showsHint() {
        return !showingDetail;
    }
}
