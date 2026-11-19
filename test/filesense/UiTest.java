package filesense;

import javax.swing.*;
import javax.swing.table.TableRowSorter;
import java.util.*;
import static filesense.Domain.*;

public final class UiTest {
    public static void main(String[] args) throws Exception {
        CoreTest.check(DropZonePanel.FLAVOR.isMimeTypeEqual(java.awt.datatransfer.DataFlavor.javaJVMLocalObjectMimeType), "drag payload is JVM-local only");
        Dictionary dictionary = new Dictionary();
        RiskEngine engine = new RiskEngine(dictionary);
        var dll = new FileItem("libraries/example.dll", "example.dll", false, 50, 0, Entry.empty());
        CoreTest.check(engine.assess(dll, Settings.defaults()).guidance() == Guidance.CAUTION, "DLL caution");
        var unknown = new FileItem("blob.bin", "blob.bin", false, Long.MAX_VALUE, 0, Entry.empty());
        CoreTest.check(engine.assess(unknown, Settings.defaults()).guidance() == Guidance.UNKNOWN, "size does not imply deletable");
        var temp = new FileItem("cache/demo.tmp", "demo.tmp", false, 10, 0, Entry.empty());
        CoreTest.check(engine.assess(temp, Settings.defaults()).guidance() == Guidance.CANDIDATE, "cache and extension justify candidate");
        CoreTest.check(engine.assess(new FileItem("demo.tmp", "demo.tmp", false, 10, 0, Entry.empty()), Settings.defaults()).guidance() != Guidance.CANDIDATE, "extension alone is insufficient");
        SwingUtilities.invokeAndWait(() -> {
            FileTableModel model = new FileTableModel();
            model.setItems(List.of(new FileItem("z.txt", "z.txt", false, 3, 0, Entry.empty()), new FileItem("a.txt", "a.txt", false, 1, 0, Entry.empty()), new FileItem("b.bin", "b.bin", false, 2, 0, Entry.empty())));
            JTable table = new JTable(model); TableRowSorter<FileTableModel> sorter = new TableRowSorter<>(model); table.setRowSorter(sorter);
            sorter.setSortKeys(List.of(new RowSorter.SortKey(0, SortOrder.ASCENDING)));
            sorter.setRowFilter(RowFilter.regexFilter("\\.txt$", 0));
            table.setRowSelectionInterval(0, 1);
            CoreTest.check(model.selectedPaths(table).equals(List.of("a.txt", "z.txt")), "filtered sorted multi selection maps exact files");
        });
        System.out.println("UiTest PASS rules and sorted/filtered multi-selection (EDT)");
    }
}
