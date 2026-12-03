package com.fleetops.ui.admin;

import com.fleetops.domain.enums.AuditEntityType;
import com.fleetops.domain.model.AuditLog;
import com.fleetops.service.admin.AuditService;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import java.util.Objects;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;

/** The read-only Audit Log tab of the Administrator screen (NFR-13). */
public class AuditLogTab extends JPanel implements AdminTab {

    private static final long serialVersionUID = 1L;
    private static final Integer[] LIMITS = {100, 250, 500, AuditService.MAX_LISTED};

    private final transient AuditService audit;
    private final RowTableModel<AuditLog> model = new RowTableModel<>(List.of(
            new RowTableModel.Column<>("Time", AuditText::time),
            new RowTableModel.Column<>("User", AuditText::user),
            new RowTableModel.Column<>("Record", AuditText::record),
            new RowTableModel.Column<>("Action", AuditText::action),
            new RowTableModel.Column<>("Old value", e -> AuditText.value(e.getOldValue())),
            new RowTableModel.Column<>("New value", e -> AuditText.value(e.getNewValue()))));
    private final JTable table = new JTable(model);
    private final JComboBox<AuditEntityType> kindBox = new JComboBox<>();
    private final JComboBox<Integer> limitBox = new JComboBox<>(LIMITS);
    private final JButton refreshButton = UiKit.secondary("Refresh");
    private final JLabel summary = new JLabel(" ");

    /** Creates the tab. */
    public AuditLogTab(AuditService audit) {
        super(new BorderLayout(0, 10));
        this.audit = Objects.requireNonNull(audit, "audit");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));

        kindBox.addItem(null);
        for (AuditEntityType type : AuditEntityType.values()) {
            kindBox.addItem(type);
        }
        kindBox.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, AuditText.kind((AuditEntityType) value), index, selected,
                        focus);
            }
        });
        limitBox.setSelectedItem(250);
        summary.setForeground(Theme.TEXT_MUTED);

        JPanel card = UiKit.card();
        card.setLayout(new BorderLayout(0, 10));
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        bar.setOpaque(false);
        bar.add(UiKit.heading("Audit Log"));
        bar.add(new JLabel("Record"));
        bar.add(kindBox);
        bar.add(new JLabel("Show last"));
        bar.add(limitBox);
        bar.add(refreshButton);
        bar.add(summary);
        card.add(bar, BorderLayout.NORTH);
        card.add(UiKit.scroll(table), BorderLayout.CENTER);
        card.add(UiKit.hint("Every override, alert action, incident status change, account change and change of a "
                + "restricted area is recorded with the user and the time (NFR-13). The log cannot be edited.", 900), BorderLayout.SOUTH);
        add(card, BorderLayout.CENTER);

        kindBox.addActionListener(e -> reload());
        limitBox.addActionListener(e -> reload());
        refreshButton.addActionListener(e -> reload());
    }

    @Override
    public void shown() {
        reload();
    }

    /** Loads the newest entries of the chosen kind in the background. */
    public void reload() {
        AuditEntityType type = (AuditEntityType) kindBox.getSelectedItem();
        int limit = (Integer) Objects.requireNonNull(limitBox.getSelectedItem());
        UiKit.run(this, () -> audit.recent(type, limit), entries -> {
            model.setRows(entries);
            summary.setText(entries.size() == 1 ? "1 entry" : entries.size() + " entries");
        });
    }

    JTable table() {
        return table;
    }

    String summaryText() {
        return summary.getText();
    }

    void chooseKind(AuditEntityType type) {
        kindBox.setSelectedItem(type);
    }
}
