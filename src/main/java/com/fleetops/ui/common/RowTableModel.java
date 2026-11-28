package com.fleetops.ui.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import javax.swing.table.AbstractTableModel;

/**
 * A read-only table of rows of one type, where each column takes its text from the row. The role screens
 * use it for their lists (users, vessels, ports, areas, voyages, alerts, reports), so a table never
 * holds anything but what the service returned.
 *
 * @param <T> the type of a row
 */
public class RowTableModel<T> extends AbstractTableModel {

    private static final long serialVersionUID = 1L;

    /**
     * One column of the table.
     *
     * @param <T> the type of a row
     * @param name the column heading
     * @param value what the column shows for a row
     */
    public record Column<T>(String name, Function<T, Object> value) {
        /**
         * Checks the name and the value function of the column.
         *
         * @throws NullPointerException if the name or the value function is {@code null}
         */
        public Column {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
        }
    }

    /** The columns. */
    private final List<Column<T>> columns;
    private final transient List<T> rows = new ArrayList<>();

    /**
     * Creates an empty table.
     *
     * @param columns the columns, in order
     */
    public RowTableModel(List<Column<T>> columns) {
        this.columns = List.copyOf(columns);
    }

    /**
     * Replaces every row.
     *
     * @param newRows the rows to show, in order
     */
    public void setRows(List<? extends T> newRows) {
        rows.clear();
        rows.addAll(newRows);
        fireTableDataChanged();
    }

    /**
     * Returns the row at an index of the model.
     *
     * @param index the model index
     * @return the row, or {@code null} if the index is outside the table
     */
    public T rowAt(int index) {
        return index < 0 || index >= rows.size() ? null : rows.get(index);
    }

    /**
     * Returns every row.
     *
     * @return an unmodifiable copy of the rows
     */
    public List<T> rows() {
        return List.copyOf(rows);
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return columns.size();
    }

    @Override
    public String getColumnName(int column) {
        return columns.get(column).name();
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        Object value = columns.get(columnIndex).value().apply(rows.get(rowIndex));
        return value == null ? "" : value;
    }

    @Override
    public boolean isCellEditable(int rowIndex, int columnIndex) {
        return false;
    }
}
