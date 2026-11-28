package com.fleetops.ui.admin;

import com.fleetops.domain.model.Report;
import com.fleetops.domain.model.ReportData;
import com.fleetops.domain.model.Voyage;
import com.fleetops.service.admin.ReportService;
import com.fleetops.service.voyage.VoyageService;
import com.fleetops.ui.common.RowTableModel;
import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.map.MapFormat;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SpinnerDateModel;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * The Reports tab (FR-61, FR-62, FR-65, FR-88): generate a voyage report for a chosen voyage or a period
 * report for a range of days, show it, save it in the database, export it to a file, and open a saved
 * report or an exported file again. A period without voyages gives the service's "There is no data"
 * report, not an error. A damaged or incompatible file is rejected by {@link ReportService} with one
 * message. Generating and opening run in the background (NFR-03). Only Administrators and Dispatchers may
 * use reports; the service enforces it (NFR-11).
 */
public class ReportsTab extends JPanel implements AdminTab {

    private static final long serialVersionUID = 1L;
    /** File extension of an exported report. */
    static final String EXTENSION = "report";
    private static final int LEFT_WIDTH = 440;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final transient ReportService reports;
    private final transient VoyageService voyages;

    /** The "Voyage report" option. */
    private final JRadioButton voyageChoice = new JRadioButton("Voyage report", true);
    /** The "Period report" option. */
    private final JRadioButton periodChoice = new JRadioButton("Period report");
    /** The voyage combo box. */
    private final JComboBox<Voyage> voyageBox = new JComboBox<>();
    /** The from spinner. */
    private final JSpinner fromSpinner = dateSpinner();
    /** The to spinner. */
    private final JSpinner toSpinner = dateSpinner();
    /** The "Generate" button. */
    private final JButton generateButton = UiKit.primary("Generate");

    /** The reports shown in the table. */
    private final RowTableModel<Report> model;
    /** The report table. */
    private final JTable reportTable;
    /** The "Open" button. */
    private final JButton openButton = UiKit.secondary("Open");
    /** The "Export..." button. */
    private final JButton exportSavedButton = UiKit.secondary("Export...");
    /** The "Open file..." button. */
    private final JButton openFileButton = UiKit.secondary("Open file...");

    /** Shows the report title. */
    private final JLabel reportTitle = UiKit.subheading("Report");
    /** The report text area. */
    private final JTextArea reportArea = new JTextArea();
    /** The "Save in database" button. */
    private final JButton saveButton = UiKit.primary("Save in database");
    /** The "Export to file..." button. */
    private final JButton exportButton = UiKit.secondary("Export to file...");

    /** The generated report that is shown and not saved yet, or {@code null}. */
    private transient Report current;
    private transient Function<String, Path> fileChooser = this::chooseFile;

    /**
     * Creates the tab.
     *
     * @param reports the report service
     * @param voyages the voyages to choose for a voyage report
     */
    public ReportsTab(ReportService reports, VoyageService voyages) {
        super(new BorderLayout(12, 0));
        this.reports = Objects.requireNonNull(reports, "reports");
        this.voyages = Objects.requireNonNull(voyages, "voyages");
        setBackground(Theme.BACKGROUND);
        setBorder(new EmptyBorder(12, 12, 12, 12));
        model = new RowTableModel<>(List.of(
                new RowTableModel.Column<>("Report", r -> ReportText.describe(r.getReportType(), r.getParameters())),
                new RowTableModel.Column<>("By", r -> r.getGeneratedBy() == null ? "" : r.getGeneratedBy().getUsername()),
                new RowTableModel.Column<>("At", r -> r.getGeneratedAt() == null ? "" : TIME.format(r.getGeneratedAt()))));
        reportTable = new JTable(model);
        add(leftColumn(), BorderLayout.WEST);
        add(reportCard(), BorderLayout.CENTER);

        ButtonGroup group = new ButtonGroup();
        group.add(voyageChoice);
        group.add(periodChoice);
        voyageChoice.addActionListener(e -> updateButtons());
        periodChoice.addActionListener(e -> updateButtons());
        voyageBox.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focus) {
                Object text = value instanceof Voyage v ? voyageText(v) : "No voyage yet";
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        generateButton.addActionListener(e -> generate());
        openButton.addActionListener(e -> openSelected());
        exportSavedButton.addActionListener(e -> exportSelected());
        openFileButton.addActionListener(e -> openFile());
        saveButton.addActionListener(e -> saveCurrent());
        exportButton.addActionListener(e -> exportCurrent());
        reportTable.getSelectionModel().addListSelectionListener(e -> updateButtons());
        updateButtons();
    }

    private static JSpinner dateSpinner() {
        JSpinner spinner = new JSpinner(new SpinnerDateModel());
        spinner.setEditor(new JSpinner.DateEditor(spinner, "yyyy-MM-dd"));
        return spinner;
    }

    /** @return how a voyage is shown in the list, for example {@code 12 · MV-3 Cygnus: Doha to Muscat (In transit)} */
    static String voyageText(Voyage v) {
        String origin = v.getOrigin() == null ? "current position" : v.getOrigin().getName();
        String destination = v.getDestination() == null ? "?" : v.getDestination().getName();
        return v.getVoyageId() + " · " + v.getVessel().getCode() + " " + v.getVessel().getName() + ": " + origin
                + " to " + destination + " (" + MapFormat.words(v.getStatus()) + ")";
    }

    private JComponent leftColumn() {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setOpaque(false);
        column.setPreferredSize(new Dimension(LEFT_WIDTH, 10));

        JPanel create = UiKit.card();
        create.setLayout(new BoxLayout(create, BoxLayout.Y_AXIS));
        voyageChoice.setOpaque(false);
        periodChoice.setOpaque(false);
        JPanel period = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        period.setOpaque(false);
        period.add(new JLabel("From"));
        period.add(fromSpinner);
        period.add(new JLabel("to"));
        period.add(toSpinner);
        JPanel generate = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        generate.setOpaque(false);
        generate.add(generateButton);
        JComponent[] rows = {UiKit.heading("Reports"), voyageChoice, voyageBox, periodChoice, period,
            UiKit.hint("A period report holds the voyages that departed on one of the days, both days included.",
                    LEFT_WIDTH - 40), generate};
        for (JComponent c : rows) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            create.add(c);
            create.add(Box.createVerticalStrut(6));
        }
        voyageBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, voyageBox.getPreferredSize().height));

        JPanel saved = UiKit.card();
        saved.setLayout(new BorderLayout(0, 8));
        saved.add(UiKit.subheading("Saved reports"), BorderLayout.NORTH);
        JScrollPane scroll = UiKit.scroll(reportTable);
        scroll.setPreferredSize(new Dimension(LEFT_WIDTH, 220));
        saved.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        actions.add(openButton);
        actions.add(exportSavedButton);
        actions.add(openFileButton);
        saved.add(actions, BorderLayout.SOUTH);

        create.setAlignmentX(LEFT_ALIGNMENT);
        saved.setAlignmentX(LEFT_ALIGNMENT);
        column.add(create);
        column.add(Box.createVerticalStrut(12));
        column.add(saved);
        return column;
    }

    private JComponent reportCard() {
        JPanel card = UiKit.card();
        card.setLayout(new BorderLayout(0, 8));
        card.add(reportTitle, BorderLayout.NORTH);
        reportArea.setEditable(false);
        reportArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, Theme.FONT_SIZE));
        reportArea.setBorder(new EmptyBorder(8, 8, 8, 8));
        reportArea.setText("Generate a report or open a saved one.");
        JScrollPane scroll = new JScrollPane(reportArea);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        card.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        actions.add(saveButton);
        actions.add(exportButton);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private void updateButtons() {
        voyageBox.setEnabled(voyageChoice.isSelected());
        fromSpinner.setEnabled(periodChoice.isSelected());
        toSpinner.setEnabled(periodChoice.isSelected());
        boolean selected = reportTable.getSelectedRow() >= 0;
        openButton.setEnabled(selected);
        exportSavedButton.setEnabled(selected);
        saveButton.setEnabled(current != null);
        exportButton.setEnabled(current != null);
    }

    @Override
    public void shown() {
        reload();
    }

    /** What the tab lists. */
    private record Loaded(List<Voyage> voyages, List<Report> reports) {
    }

    /** Loads the voyages and the saved reports in the background. */
    public void reload() {
        UiKit.run(this, () -> new Loaded(voyages.listVoyages(), reports.listReports()), loaded -> {
            Object keep = voyageBox.getSelectedItem();
            voyageBox.removeAllItems();
            for (Voyage v : loaded.voyages()) {
                voyageBox.addItem(v);
                if (keep instanceof Voyage k && k.getVoyageId() == v.getVoyageId()) {
                    voyageBox.setSelectedItem(v);
                }
            }
            model.setRows(loaded.reports());
            updateButtons();
        });
    }

    /** Generates the chosen report in the background and shows it (FR-61, FR-88). */
    void generate() {
        String type;
        Map<String, String> parameters;
        if (voyageChoice.isSelected()) {
            Voyage voyage = (Voyage) voyageBox.getSelectedItem();
            type = ReportService.TYPE_VOYAGE;
            parameters = voyage == null ? Map.of()
                    : Map.of(ReportService.PARAM_VOYAGE_ID, String.valueOf(voyage.getVoyageId()));
        } else {
            type = ReportService.TYPE_PERIOD;
            parameters = Map.of(ReportService.PARAM_FROM, day(fromSpinner), ReportService.PARAM_TO, day(toSpinner));
        }
        generateButton.setEnabled(false);
        UiKit.run(this, () -> {
            Report report = reports.generate(type, parameters);
            return new Shown(report, reports.open(report));
        }, shown -> {
            current = shown.report();
            show(shown.data(), "Not saved yet");
        }, () -> generateButton.setEnabled(true));
    }

    /** A report and its content. */
    private record Shown(Report report, ReportData data) {
    }

    private static String day(JSpinner spinner) {
        Date date = (Date) spinner.getValue();
        return LocalDate.ofInstant(date.toInstant(), ZoneId.systemDefault()).toString();
    }

    private void show(ReportData data, String note) {
        reportTitle.setText(data.getTitle() + "  ·  " + note);
        reportArea.setText(ReportText.format(data));
        reportArea.setCaretPosition(0);
        updateButtons();
    }

    private void saveCurrent() {
        Report report = current;
        if (report == null) {
            return;
        }
        UiKit.call(this, () -> reports.saveReport(report), () -> {
            current = null;
            reportTitle.setText(reportTitle.getText().replace("Not saved yet", "Saved in the database"));
            reload();
        });
    }

    private void exportCurrent() {
        if (current != null) {
            export(current);
        }
    }

    private void openSelected() {
        Report report = UiKit.selected(reportTable, model);
        if (report == null) {
            return;
        }
        UiKit.run(this, () -> reports.open(report), data -> {
            current = null;
            show(data, "Saved report");
        });
    }

    private void exportSelected() {
        Report report = UiKit.selected(reportTable, model);
        if (report != null) {
            export(report);
        }
    }

    private void export(Report report) {
        Path file = fileChooser.apply("save");
        if (file == null) {
            return;
        }
        Path target = withExtension(file);
        UiKit.call(this, () -> reports.exportReport(report, target),
                () -> UiKit.info(this, "The report was exported to " + target + "."));
    }

    /** Opens an exported report file and shows it; nothing is stored (FR-62, FR-65). */
    void openFile() {
        Path file = fileChooser.apply("open");
        if (file == null) {
            return;
        }
        UiKit.run(this, () -> reports.importReport(file), data -> {
            current = null;
            show(data, "From file " + file.getFileName());
        });
    }

    private Path chooseFile(String purpose) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("FleetOps report (*." + EXTENSION + ")", EXTENSION));
        int answer = "save".equals(purpose) ? chooser.showSaveDialog(this) : chooser.showOpenDialog(this);
        File chosen = chooser.getSelectedFile();
        return answer == JFileChooser.APPROVE_OPTION && chosen != null ? chosen.toPath() : null;
    }

    /** @return the path with the report extension added if it has none */
    static Path withExtension(Path file) {
        String name = file.getFileName().toString();
        return name.contains(".") ? file : file.resolveSibling(name + "." + EXTENSION);
    }

    /** Replaces the file chooser, for tests. */
    void setFileChooser(Function<String, Path> chooser) {
        fileChooser = Objects.requireNonNull(chooser, "chooser");
    }

    /** Chooses a period report for the given days, for tests. */
    void choosePeriod(LocalDate from, LocalDate to) {
        periodChoice.setSelected(true);
        fromSpinner.setValue(Date.from(from.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        toSpinner.setValue(Date.from(to.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        updateButtons();
    }

    /** @return the text of the shown report, for tests */
    String reportText() {
        return reportArea.getText();
    }

    /** @return the number of voyages to choose from, for tests */
    int voyageCount() {
        return voyageBox.getItemCount();
    }
}
