package filesense;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.util.*;
import static filesense.Domain.*;
import static filesense.Messages.text;

public final class FileTableModel extends AbstractTableModel {
    private static final long serialVersionUID = 1L;
    private List<FileItem> items = List.of();
    private final String[] columns = {"column.name", "column.type", "column.size", "column.modified", "column.state"};
    public void setItems(List<FileItem> items) { this.items = List.copyOf(items); fireTableDataChanged(); }
    public FileItem item(int row) { return items.get(row); }
    public List<FileItem> items() { return items; }
    public List<String> selectedPaths(JTable table) { return Arrays.stream(table.getSelectedRows()).map(table::convertRowIndexToModel).mapToObj(r -> items.get(r).path()).toList(); }
    @Override public int getRowCount() { return items.size(); }
    @Override public int getColumnCount() { return columns.length; }
    @Override public String getColumnName(int column) { return text(columns[column]); }
    @Override public Class<?> getColumnClass(int column) { return column == 2 ? Long.class : column == 3 ? Date.class : String.class; }
    @Override public Object getValueAt(int row, int column) {
        FileItem item = items.get(row);
        return switch (column) {
            case 0 -> item.name(); case 1 -> item.directory() ? text("type.folder") : Dictionary.extension(item.name()).toUpperCase(Locale.ROOT);
            case 2 -> item.size(); case 3 -> new Date(item.modified());
            default -> text("category." + item.entry().category()) + " / " + text("operation." + item.entry().operation());
        };
    }
}
