package com.fleetops.ui.admin;

import com.fleetops.domain.model.SettingsSnapshot;
import com.fleetops.service.admin.SettingsService;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.io.File;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;

class SnapshotsPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    static final String EXTENSION = "snapshot";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String RESTORE_QUESTION = "Restoring replaces the current fuel settings, position "
            + "tolerance and alert rules with those of the snapshot. Settings that are not in the snapshot are kept. "
            + "Continue?";

    private final transient SettingsService settings;
    private final transient Runnable onRestored;
    private final RowTableModel<SettingsSnapshot> model;
    private final JTable snapshotTable;
    private final JTextField nameField = new JTextField(16);
    private final JButton saveButton = UiKit.primary("Save snapshot");
    private final JButton restoreButton = UiKit.secondary("Restore");
    private final JButton exportButton = UiKit.secondary("Export to file...");
    private final JButton fileButton = UiKit.secondary("Restore from file...");
    private final JLabel status = new JLabel(" ");
    private transient Predicate<String> confirmer = q -> UiKit.confirm(this, q, "Restore");

    SnapshotsPanel(SettingsService settings, Runnable onRestored) {
        super(new BorderLayout(0, 8));
        this.settings = Objects.requireNonNull(settings, "settings");
        this.onRestored = Objects.requireNonNull(onRestored, "onRestored");
        setOpaque(false);
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Name", SettingsSnapshot::getName),
                new RowTableModel.Column<>("Saved by", s -> s.getCreatedBy() == null ? "" : s.getCreatedBy().getUsername()),
                new RowTableModel.Column<>("Saved at", s -> s.getCreatedAt() == null ? "" : TIME.format(s.getCreatedAt()))));
        snapshotTable = new JTable(model);

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(UiKit.subheading("Settings snapshots"), BorderLayout.NORTH);
        JPanel saveRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        saveRow.setOpaque(false);
        saveRow.add(new JLabel("Name"));
        saveRow.add(nameField);
        saveRow.add(saveButton);
        top.add(saveRow, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);
        JScrollPane scroll = UiKit.scroll(snapshotTable);
        scroll.setPreferredSize(new Dimension(UiKit.TEXT_WIDTH, 150));
        add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        actions.add(restoreButton);
        actions.add(exportButton);
        actions.add(fileButton);
        actions.add(Box.createHorizontalStrut(6));
        status.setForeground(Theme.TEXT_MUTED);
        actions.add(status);
        add(actions, BorderLayout.SOUTH);

        saveButton.addActionListener(e -> saveSnapshot());
        restoreButton.addActionListener(e -> restoreSelected());
        exportButton.addActionListener(e -> exportSelected());
        fileButton.addActionListener(e -> chooseFileToRestore());
        snapshotTable.getSelectionModel().addListSelectionListener(e -> updateButtons());
        updateButtons();
    }

    private void updateButtons() {
        boolean selected = snapshotTable.getSelectedRow() >= 0;
        restoreButton.setEnabled(selected);
        exportButton.setEnabled(selected);
    }

    void reload() {
        UiKit.run(this, settings::listSnapshots, list -> {
            model.setRows(list);
            updateButtons();
        });
    }

    void saveSnapshot() {
        String name = nameField.getText();
        UiKit.run(this, () -> settings.saveSnapshot(name), saved -> {
            nameField.setText("");
            status.setText("Snapshot \"" + saved.getName() + "\" saved.");
            reload();
        });
    }

    private void restoreSelected() {
        SettingsSnapshot snapshot = UiKit.selected(snapshotTable, model);
        if (snapshot == null || !confirmer.test(RESTORE_QUESTION)) {
            return;
        }
        int id = snapshot.getSnapshotId();
        String name = snapshot.getName();
        UiKit.call(this, () -> settings.restoreSnapshot(id, true), () -> restored("Snapshot \"" + name + "\" restored."));
    }

    private void exportSelected() {
        SettingsSnapshot snapshot = UiKit.selected(snapshotTable, model);
        if (snapshot == null) {
            return;
        }
        JFileChooser chooser = chooser();
        chooser.setSelectedFile(new File(snapshot.getName().replaceAll("[^A-Za-z0-9._-]", "_") + "." + EXTENSION));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            exportTo(snapshot, withExtension(chooser.getSelectedFile().toPath()));
        }
    }

    void exportTo(SettingsSnapshot snapshot, Path file) {
        int id = snapshot.getSnapshotId();
        UiKit.call(this, () -> settings.exportSnapshot(id, file), () -> status.setText("Exported to " + file.getFileName() + "."));
    }

    private void chooseFileToRestore() {
        JFileChooser chooser = chooser();
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            restoreFrom(chooser.getSelectedFile().toPath());
        }
    }

    void restoreFrom(Path file) {
        if (!confirmer.test(RESTORE_QUESTION)) {
            return;
        }
        UiKit.call(this, () -> settings.restoreFromFile(file, true),
                () -> restored("Settings restored from " + file.getFileName() + "."));
    }

    private void restored(String message) {
        status.setText(message);
        onRestored.run();
    }

    private static JFileChooser chooser() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("FleetOps settings snapshot (*." + EXTENSION + ")", EXTENSION));
        return chooser;
    }

    static Path withExtension(Path file) {
        String name = file.getFileName().toString();
        return name.contains(".") ? file : file.resolveSibling(name + "." + EXTENSION);
    }

    void setConfirmer(Predicate<String> answer) {
        confirmer = Objects.requireNonNull(answer, "answer");
    }

    JTable table() {
        return snapshotTable;
    }

    void clickRestore() {
        restoreButton.doClick();
    }

    String statusText() {
        return status.getText();
    }

    void setSnapshotName(String name) {
        nameField.setText(name);
    }
}
