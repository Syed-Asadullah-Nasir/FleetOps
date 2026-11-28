package com.fleetops.ui.admin;

import com.fleetops.service.fleet.ImportService;
import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import com.fleetops.ui.common.ErrorMessages;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.File;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * The Data Import tab: import vessels, ports and the navigable water from the TA's fleet JSON file
 * (FR-11, FR-12). The Administrator chooses the file and what happens to IDs that already exist, skip or
 * update (FR-86). {@link ImportService} checks the whole file first (FR-13, FR-14), imports everything in
 * one transaction or nothing, never changes the file (FR-15) and returns the summary shown here: what was
 * imported, skipped and flagged. A refused file, such as the original {@code fleet.json} with its crossing
 * edges and spike, shows its list of problems in the same place, and nothing is changed.
 */
public class ImportTab extends JPanel implements AdminTab {

    private static final long serialVersionUID = 1L;
    private static final int TEXT_WIDTH = 620;

    private final transient ImportService imports;
    private final transient Runnable afterImport;
    /** The file label. */
    private final JLabel fileLabel = new JLabel("No file chosen");
    /** The "Choose file..." button. */
    private final JButton chooseButton = UiKit.secondary("Choose file...");
    /** The "Skip records whose ID already exists" option. */
    private final JRadioButton skipButton = new JRadioButton("Skip records whose ID already exists", true);
    /** The "Update records whose ID already exists" option. */
    private final JRadioButton updateButton = new JRadioButton("Update records whose ID already exists");
    /** The "Import" button. */
    private final JButton importButton = UiKit.primary("Import");
    /** The summary text area. */
    private final JTextArea summary = new JTextArea(18, 60);
    private transient File file;

    /**
     * Creates the tab.
     *
     * @param imports the import service
     * @param afterImport runs on the Swing thread after a successful import, for example to reload the map
     */
    public ImportTab(ImportService imports, Runnable afterImport) {
        super(new BorderLayout());
        this.imports = Objects.requireNonNull(imports, "imports");
        this.afterImport = Objects.requireNonNull(afterImport, "afterImport");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        add(card(), BorderLayout.CENTER);
        ButtonGroup group = new ButtonGroup();
        group.add(skipButton);
        group.add(updateButton);
        chooseButton.addActionListener(e -> chooseFile());
        importButton.addActionListener(e -> importFleetData());
        importButton.setEnabled(false);
        File data = new File("data", "fleet_adjusted.json");
        if (data.isFile()) {
            setFile(data);
        }
    }

    private JComponent card() {
        JPanel card = UiKit.card();
        card.setLayout(new BorderLayout(0, 10));
        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JComponent[] rows = {UiKit.heading("Data Import"),
            UiKit.hint("Imports the ports, the vessels and the navigable-water polygon from the fleet JSON file. "
                    + "The whole file is checked first; if anything is wrong nothing is imported and every problem "
                    + "is listed below. The file itself is never changed.", TEXT_WIDTH),
            row(chooseButton, fileLabel), skipButton, updateButton, row(importButton)};
        for (JComponent c : rows) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            skipButton.setOpaque(false);
            updateButton.setOpaque(false);
            top.add(c);
            top.add(javax.swing.Box.createVerticalStrut(6));
        }
        card.add(top, BorderLayout.NORTH);
        summary.setEditable(false);
        summary.setLineWrap(true);
        summary.setWrapStyleWord(true);
        summary.setFont(Theme.font(Font.PLAIN, Theme.FONT_SIZE));
        summary.setBorder(new EmptyBorder(8, 8, 8, 8));
        summary.setText("The summary of the import will be shown here.");
        summary.setForeground(Theme.TEXT_MUTED);
        JScrollPane scroll = new JScrollPane(summary);
        scroll.setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Theme.BORDER), "Summary"));
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private static JPanel row(JComponent... items) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setOpaque(false);
        for (JComponent item : items) {
            row.add(item);
        }
        return row;
    }

    @Override
    public void shown() {
        // Nothing to load: the tab only acts when the Administrator imports a file.
    }

    private void chooseFile() {
        JFileChooser chooser = new JFileChooser(file != null ? file.getParentFile() : new File("data"));
        chooser.setFileFilter(new FileNameExtensionFilter("Fleet JSON file (*.json)", "json"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            setFile(chooser.getSelectedFile());
        }
    }

    /**
     * Chooses the file to import.
     *
     * @param chosen the fleet file
     */
    void setFile(File chosen) {
        file = chosen;
        fileLabel.setText(chosen.getPath());
        importButton.setEnabled(true);
    }

    /** Imports the chosen file in the background (NFR-03) and shows the summary or the problems. */
    public void importFleetData() {
        if (file == null) {
            return;
        }
        File chosen = file;
        String choice = updateButton.isSelected() ? ImportService.UPDATE : ImportService.SKIP;
        importButton.setEnabled(false);
        chooseButton.setEnabled(false);
        summary.setForeground(Theme.TEXT_MUTED);
        summary.setText("Importing " + chosen.getName() + "...");
        Consumer<Runnable> unlock = next -> {
            importButton.setEnabled(true);
            chooseButton.setEnabled(true);
            next.run();
        };
        Background.run(() -> imports.importFleet(chosen, choice), text -> unlock.accept(() -> {
            summary.setForeground(Theme.TEXT);
            summary.setText(text);
            summary.setCaretPosition(0);
            afterImport.run();
        }), error -> unlock.accept(() -> {
            ErrorDialogs.logIfUnexpected(error);
            summary.setForeground(Theme.ERROR);
            summary.setText(ErrorMessages.messageFor(error));
            summary.setCaretPosition(0);
        }));
    }

    /** @return the summary text, for tests */
    String summaryText() {
        return summary.getText();
    }

    /** Chooses update for existing IDs, for tests. */
    void chooseUpdate() {
        updateButton.setSelected(true);
    }
}
