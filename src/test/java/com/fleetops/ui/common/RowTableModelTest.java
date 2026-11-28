package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RowTableModelTest {

    private record Item(String name, Integer count) {
    }

    private final RowTableModel<Item> model = new RowTableModel<>(List.of(
            new RowTableModel.Column<>("Name", Item::name),
            new RowTableModel.Column<>("Count", Item::count)));

    @Test
    void columnsShowTheValuesOfEachRow() {
        model.setRows(List.of(new Item("a", 1), new Item("b", null)));

        assertEquals(2, model.getRowCount());
        assertEquals(2, model.getColumnCount());
        assertEquals("Count", model.getColumnName(1));
        assertEquals("a", model.getValueAt(0, 0));
        assertEquals(1, model.getValueAt(0, 1));
        assertEquals("", model.getValueAt(1, 1), "a missing value shows as empty");
        assertFalse(model.isCellEditable(0, 0));
    }

    @Test
    void setRowsReplacesEverythingAndTellsTheTable() {
        AtomicInteger changes = new AtomicInteger();
        model.addTableModelListener(e -> changes.incrementAndGet());
        model.setRows(List.of(new Item("a", 1)));
        model.setRows(List.of(new Item("c", 3), new Item("d", 4)));

        assertEquals(2, changes.get());
        assertEquals(List.of(new Item("c", 3), new Item("d", 4)), model.rows());
        assertEquals(new Item("d", 4), model.rowAt(1));
        assertNull(model.rowAt(2));
        assertNull(model.rowAt(-1));
    }
}
