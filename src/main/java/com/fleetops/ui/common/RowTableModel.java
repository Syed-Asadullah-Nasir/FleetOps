package com.fleetops.ui.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import javax.swing.table.AbstractTableModel;

/** A read-only table of rows of one type, where each column takes its text from the row. */
public class RowTableModel<T> extends AbstractTableModel {

    private static final long serialVersionUID = 1L;

    /** One column of the table. */
    public record Column<T>(String name, Function<T, Object> value) {
        /** Checks the name and the value function of the column. */
        public Column {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
        }
    }

    private final List<Column<T>> columns;
    private final transient List<T> rows = new ArrayList<>();

    /** Creates an empty table. */
    public RowTableModel(List<Column<T>> columns) {
        this.columns = List.copyOf(columns);
    }

    /** Replaces every row. */
    public void setRows(List<? extends T> newRows) {
        rows.clear();
        rows.addAll(newRows);
        fireTableDataChanged();
    }

    /** Returns the row at an index of the model. */
    public T rowAt(int index) {
        return index < 0 || index >= rows.size() ? null : rows.get(index);
    }

    /** Returns every row. */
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
