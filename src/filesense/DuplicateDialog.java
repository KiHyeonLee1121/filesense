package filesense;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import static filesense.Domain.*;
import static filesense.Messages.text;

final class DuplicateDialog extends JDialog {
    private static final long serialVersionUID = 1L;
    private final DuplicateScan scanner;
    private final Consumer<String> reveal;
    private final JLabel status = new JLabel();
    private final JLabel hash = new JLabel(" ");
    private final JLabel hint = new JLabel(text("dup.select"));
    private final JButton open = Style.button("dup.open","arrow",Style.Tone.PRIMARY,this::revealSelection);
    private final JButton scan = Style.button("dup.rescan","refresh",Style.Tone.OUTLINE,this::toggleScan);
    private final DefaultListModel<String> labels = new DefaultListModel<>();
    private final JList<String> groups = new JList<>(labels);
    private final DefaultTableModel model = new DefaultTableModel(new String[]{
        text("dup.compare"), text("detail.path"), text("column.modified"), text("column.state")}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private List<DuplicateScan.Group> results = List.of();
    private SwingWorker<?,?> job;

    DuplicateDialog(JFrame owner, FileService files, String folder, Consumer<String> reveal) {
        super(owner, text("dup.title"), true);
        scanner = new DuplicateScan(files,folder);
        this.reveal = reveal;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { stop(); }
        });
        JPanel body = new JPanel(new BorderLayout(12, 14));
        body.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        setContentPane(body);
        JLabel title = new JLabel(text("dup.heading"));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        status.setForeground(Style.BLUE);
        body.add(lines(title, new JLabel(text("dup.scope")), status), BorderLayout.NORTH);
        groups.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        groups.setFixedCellHeight(40);
        groups.setSelectionBackground(Style.BLUE);
        groups.setSelectionForeground(Color.WHITE);
        groups.addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) selectGroup(); });
        JScrollPane list = new JScrollPane(groups);
        list.setPreferredSize(new Dimension(212, 250));
        table.setRowHeight(36);
        table.setShowGrid(false);
        table.setFillsViewportHeight(true);
        table.setSelectionBackground(Style.BLUE);
        table.setSelectionForeground(Color.WHITE);
        table.getTableHeader().setPreferredSize(new Dimension(0, 34));
        table.getTableHeader().setFont(table.getFont().deriveFont(Font.BOLD));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.getSelectionModel().addListSelectionListener(e -> {
            int row = table.getSelectedRow();
            open.setEnabled(job == null && row >= 0);
            String path = row < 0 ? null : model.getValueAt(row, 1).toString();
            hint.setText(path == null ? text("dup.select") : text("dup.path", path));
            hint.setToolTipText(path == null ? null : text("dup.path", path));
        });
        int[] widths = {92, 338, 159, 104};
        for (int i=0; i<widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        JPanel comparison = new JPanel(new BorderLayout(8, 8));
        comparison.add(list, BorderLayout.WEST);
        JPanel right = new JPanel(new BorderLayout(0, 8));
        right.add(hash, BorderLayout.NORTH);
        right.add(new JScrollPane(table));
        right.add(hint, BorderLayout.SOUTH);
        comparison.add(right);
        body.add(comparison);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 3));
        JButton close = Style.button("dialog.close","",Style.Tone.QUIET,this::dispose);
        buttons.add(scan); buttons.add(open); buttons.add(close);
        body.add(lines(new JLabel(text("dup.explain")),new JLabel(text("dup.note")),
            new JLabel(text("dup.skipped")), buttons), BorderLayout.SOUTH);
        setSize(Math.min(1050, owner.getWidth()), Math.min(620, owner.getHeight()));
        setLocationRelativeTo(owner);
    }

    private static JPanel lines(Component... components) {
        JPanel panel = new JPanel(new GridLayout(0, 1, 0, 3));
        for (Component c : components) panel.add(c);
        return panel;
    }

    void showResults() { start(); setVisible(true); }

    private void busy(SwingWorker<?,?> next) {
        job = next;
        groups.setEnabled(job == null);
        table.setEnabled(job == null);
        scan.setText(text(job == null ? "dup.rescan" : "dup.cancel"));
        open.setEnabled(job == null && table.getSelectedRow() >= 0);
    }

    private void toggleScan() { if (job == null) start(); else stop(); }

    private void stop() {
        if (job != null) {
            var current = job;
            busy(null);
            current.cancel(true);
            status.setText(text("dup.stopped"));
        }
    }

    private void start() {
        labels.clear();
        results = List.of();
        model.setRowCount(0);
        hash.setText(" ");
        hint.setText(text("dup.select"));
        status.setText(text("dup.progress",0));
        var task = new SwingWorker<DuplicateScan.Result, Integer>() {
            @Override protected DuplicateScan.Result doInBackground() throws Exception {
                return scanner.run(n -> publish(n));
            }
            @Override protected void process(List<Integer> n) {
                if (job == this) status.setText(text("dup.progress", n.get(n.size()-1)));
            }
            @Override protected void done() {
                if (job != this) return;
                busy(null);
                try {
                    var report = get();
                    results = report.groups();
                    status.setText(text("dup.results", results.size(), Messages.bytes(report.redundant()),
                        report.scanned(), report.skipped(), report.aliases()));
                    for (var group : results)
                        labels.addElement(text("dup.group", labels.size()+1, group.copies().size(), Messages.bytes(group.redundant())));
                    if (!results.isEmpty()) groups.setSelectedIndex(0);
                    else hint.setText(text("dup.empty"));
                } catch (Exception ex) { status.setText(text("dup.error")); }
            }
        };
        busy(task);
        task.execute();
    }

    private void selectGroup() {
        model.setRowCount(0);
        int index = groups.getSelectedIndex();
        if (index < 0) return;
        var group = results.get(index);
        hash.setText(text("dup.file", Messages.bytes(group.bytes()), group.copies().get(0).fingerprint().sha256().substring(0, 20)));
        for (var copy : group.copies()) {
            var file = copy.file();
            var role = switch (file.entry().category()) {
                case NEEDED -> "dup.protect";
                case DELETE -> "dup.pending";
                default -> model.getRowCount() == 0 ? "dup.keep" : "dup.review";
            };
            model.addRow(new Object[]{text(role), file.path(),
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date(file.modified())),
                text("category." + file.entry().category())});
        }
        table.setRowSelectionInterval(0,0);
    }

    private void revealSelection() {
        int index = groups.getSelectedIndex(), row = table.getSelectedRow();
        if (index < 0 || row < 0 || job != null) return;
        var group = results.get(index);
        var pick = group.copies().get(row);
        var task = new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                for (var copy : group.copies()) if (isCancelled() || !scanner.current(copy)) return false;
                return true;
            }
            @Override protected void done() {
                if (job != this) return;
                busy(null);
                try {
                    if (get()) {
                        dispose();
                        reveal.accept(pick.file().path());
                        return;
                    }
                } catch (Exception ignored) { }
                status.setText(text("dup.changed"));
            }
        };
        busy(task);
        task.execute();
    }
}
