package filesense;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.event.*;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static filesense.Domain.*;
import static filesense.Messages.text;

public final class MainFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private final FileService files;
    private final RiskEngine risk;
    private final DeleteService deletion;
    private final FileTableModel model = new FileTableModel();
    private final JTable table = new JTable(model);
    private final TableRowSorter<FileTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField(20);
    private final JComboBox<String> extensions = new JComboBox<>();
    private final JComboBox<String> states = new JComboBox<>();
    private final JComboBox<String> sizes = new JComboBox<>(new String[]{text("filter.size"), text("filter.large")});
    private final JTextArea details = new JTextArea();
    private final JLabel hover = new JLabel(text("hover.empty"));
    private final JLabel breadcrumb = new JLabel("data/workspace");
    private final JLabel status = new JLabel(text("ready"));
    private final JLabel selection = new JLabel();
    private final JLabel modelStatus = new JLabel(text("semantic.loading"));
    private final Map<Category, DropZonePanel> zones = new EnumMap<>(Category.class);
    private final Object dragOwner = new Object();
    private final Deque<String> back = new ArrayDeque<>();
    private String folder = "";
    private String selectedPath = "";
    private long listingGeneration;
    private long detailGeneration;
    private int hoverRow = -1;
    private boolean updatingFilters;
    private boolean busy;
    private final javax.swing.Timer hoverTimer;
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "filesense-analysis"); t.setDaemon(true); return t; });
    private Future<?> detailJob;
    private SemanticAnalyzer semantic = SemanticAnalyzer.unavailable();
    private final Path project;

    public MainFrame(Path project, FileService files, Dictionary dictionary) {
        super(text("app.title")); this.project = project; this.files = files; risk = new RiskEngine(dictionary); deletion = new DeleteService(files);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE); setMinimumSize(new Dimension(1080, 760)); setSize(1360, 900); setLocationRelativeTo(null);
        JPanel content = new JPanel(new BorderLayout(16, 16)); content.setBorder(BorderFactory.createEmptyBorder(20, 24, 16, 24)); content.setBackground(new Color(243, 246, 250)); setContentPane(content);
        content.add(header(), BorderLayout.NORTH);
        JPanel center = new JPanel(new BorderLayout(16, 16)); center.setOpaque(false);
        center.add(explorer(), BorderLayout.CENTER); center.add(dropZones(), BorderLayout.EAST); content.add(center, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout()); bottom.setOpaque(false); bottom.add(status, BorderLayout.WEST); bottom.add(modelStatus, BorderLayout.EAST); content.add(bottom, BorderLayout.SOUTH);
        hoverTimer = new javax.swing.Timer(220, e -> showHover()); hoverTimer.setRepeats(false);
        table.addMouseMotionListener(new MouseMotionAdapter() { @Override public void mouseMoved(MouseEvent e) { int row = table.rowAtPoint(e.getPoint()); if (hoverRow != row) { hoverRow = row; hoverTimer.restart(); table.repaint(); } } });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseExited(MouseEvent e) { hoverTimer.stop(); hoverRow = -1; hover.setText(text("hover.empty")); table.repaint(); }
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) openSelectedFolder(); }
        });
        addWindowListener(new WindowAdapter() { @Override public void windowClosed(WindowEvent e) { analyzer.shutdownNow(); CompletableFuture.runAsync(() -> semantic.close()); } });
        refresh(false);
        analyzer.submit(() -> {
            SemanticAnalyzer loaded = SemanticAnalyzer.open(project.resolve("models"), dictionary);
            SwingUtilities.invokeLater(() -> { if (!isDisplayable()) { CompletableFuture.runAsync(loaded::close); return; } semantic = loaded; modelStatus.setText(text(loaded.available() ? "semantic.ready" : "semantic.missing")); if (table.getSelectedRow() >= 0) showSelected(); });
        });
        SwingUtilities.invokeLater(() -> {
            if (files.readOnly()) showError(files.warning());
            else if (!files.settings().configured()) settings();
        });
    }
    private JPanel header() {
        JPanel panel = new JPanel(new BorderLayout(0, 16)); panel.setOpaque(false);
        JPanel branding = new JPanel(new BorderLayout()); branding.setOpaque(false);
        JLabel title = new JLabel("FileSense"); title.setFont(title.getFont().deriveFont(Font.BOLD, 30f)); title.setForeground(new Color(28, 45, 68));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0)); left.setOpaque(false); left.add(title); left.add(new JLabel(text("app.subtitle"))); branding.add(left, BorderLayout.WEST);
        JLabel scope = new JLabel(text("app.scope")); scope.setForeground(new Color(88, 104, 126)); branding.add(scope, BorderLayout.EAST); panel.add(branding, BorderLayout.NORTH);
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0)); tools.setOpaque(false);
        tools.add(button("nav.back", () -> { if (!back.isEmpty()) { folder = back.pop(); refresh(false); } }));
        tools.add(button("nav.up", () -> { int slash = folder.lastIndexOf('/'); navigate(slash < 0 ? "" : folder.substring(0, slash)); }));
        tools.add(button("nav.folder", this::chooseFolder)); tools.add(button("nav.refresh", () -> refresh(true)));
        tools.add(button("nav.settings", this::settings)); tools.add(button("nav.queue", this::showQueue)); tools.add(button("nav.history", this::showHistory));
        panel.add(tools, BorderLayout.SOUTH); return panel;
    }
    private JPanel explorer() {
        JPanel panel = new JPanel(new BorderLayout(0, 10)); panel.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, 9)); top.setOpaque(false); breadcrumb.setFont(breadcrumb.getFont().deriveFont(Font.BOLD, 14f)); top.add(breadcrumb, BorderLayout.NORTH);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0)); filters.setOpaque(false);
        search.setToolTipText(text("search.hint")); filters.add(new JLabel(text("search.hint"))); filters.add(search);
        extensions.addItem(text("filter.all")); extensions.setPreferredSize(new Dimension(120, 28)); filters.add(extensions);
        states.addItem(text("filter.state")); for (Category category : Category.values()) states.addItem(text("category." + category)); filters.add(states); filters.add(sizes);
        top.add(filters, BorderLayout.SOUTH); panel.add(top, BorderLayout.NORTH);
        search.getDocument().addDocumentListener(new DocumentListener() { public void insertUpdate(DocumentEvent e) { filter(); } public void removeUpdate(DocumentEvent e) { filter(); } public void changedUpdate(DocumentEvent e) { filter(); } });
        extensions.addActionListener(e -> filter()); states.addActionListener(e -> filter()); sizes.addActionListener(e -> filter());
        table.setRowSorter(sorter); table.setRowHeight(36); table.setShowGrid(false); table.setIntercellSpacing(new Dimension(0, 0)); table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION); table.getTableHeader().setReorderingAllowed(false); table.getTableHeader().setPreferredSize(new Dimension(0, 36));
        table.setDefaultRenderer(String.class, new RowRenderer()); table.setDefaultRenderer(Long.class, new RowRenderer()); table.setDefaultRenderer(Date.class, new RowRenderer());
        table.getColumnModel().getColumn(0).setPreferredWidth(270); table.getColumnModel().getColumn(1).setPreferredWidth(80); table.getColumnModel().getColumn(2).setPreferredWidth(95); table.getColumnModel().getColumn(3).setPreferredWidth(150); table.getColumnModel().getColumn(4).setPreferredWidth(210);
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) { updateSelection(); showSelected(); } });
        table.setDragEnabled(true); table.setTransferHandler(new TransferHandler() {
            private static final long serialVersionUID = 1L;
            @Override public int getSourceActions(JComponent c) { return COPY; }
            @Override protected Transferable createTransferable(JComponent c) {
                DropZonePanel.Payload payload = new DropZonePanel.Payload(dragOwner, model.selectedPaths(table));
                return new Transferable() {
                    public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DropZonePanel.FLAVOR}; }
                    public boolean isDataFlavorSupported(DataFlavor flavor) { return flavor.equals(DropZonePanel.FLAVOR); }
                    public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException { if (!isDataFlavorSupported(flavor)) throw new UnsupportedFlavorException(flavor); return payload; }
                };
            }
        });
        table.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "openFolder"); table.getActionMap().put("openFolder", new AbstractAction() { public void actionPerformed(ActionEvent e) { openSelectedFolder(); } });
        JPanel listing = new JPanel(new BorderLayout()); listing.setOpaque(false); listing.add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel tableFooter = new JPanel(new BorderLayout()); tableFooter.setOpaque(false); tableFooter.add(selection, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 3)); actions.setOpaque(false);
        actions.add(button("nav.reset", () -> classify(model.selectedPaths(table), Category.NONE, false)));
        actions.add(button("nav.unprotect", this::unprotect)); tableFooter.add(actions, BorderLayout.EAST); listing.add(tableFooter, BorderLayout.SOUTH);
        details.setEditable(false); details.setLineWrap(true); details.setWrapStyleWord(true); details.setMargin(new Insets(14, 16, 14, 16)); details.setText(text("detail.empty")); details.setFont(new Font("Malgun Gothic", Font.PLAIN, 13));
        JPanel detailPanel = new JPanel(new BorderLayout(0, 6)); detailPanel.setOpaque(false); JLabel detailTitle = new JLabel(text("detail.title")); detailTitle.setFont(detailTitle.getFont().deriveFont(Font.BOLD, 16f)); detailPanel.add(detailTitle, BorderLayout.NORTH); detailPanel.add(new JScrollPane(details), BorderLayout.CENTER);
        hover.setForeground(new Color(76, 100, 124)); hover.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0)); detailPanel.add(hover, BorderLayout.SOUTH);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, listing, detailPanel); split.setBorder(null); split.setOpaque(false); split.setResizeWeight(0.58); split.setDividerLocation(340); panel.add(split, BorderLayout.CENTER); return panel;
    }
    private JPanel dropZones() {
        JPanel panel = new JPanel(new GridLayout(3, 1, 0, 14)); panel.setOpaque(false); panel.setPreferredSize(new Dimension(265, 0));
        Color[] colors = {new Color(177, 68, 66), new Color(154, 112, 40), new Color(39, 114, 104)}; int i = 0;
        for (Category category : List.of(Category.DELETE, Category.UNKNOWN, Category.NEEDED)) {
            DropZonePanel zone = new DropZonePanel(category, colors[i++], dragOwner, paths -> classify(paths, category, false), () -> classify(model.selectedPaths(table), category, false));
            zones.put(category, zone); panel.add(zone);
        }
        return panel;
    }
    private JButton button(String key, Runnable action) { JButton button = new JButton(text(key)); button.addActionListener(e -> action.run()); return button; }
    private void navigate(String target) { if (busy || target.equals(folder)) return; back.push(folder); folder = target; refresh(false); }
    private void openSelectedFolder() { int row = table.getSelectedRow(); if (row < 0) return; FileItem item = model.item(table.convertRowIndexToModel(row)); if (item.directory()) navigate(item.path()); }
    private void chooseFolder() {
        List<String> options = new ArrayList<>(); options.add(""); for (FileItem item : model.items()) if (item.directory()) options.add(item.path());
        Object chosen = JOptionPane.showInputDialog(this, text("nav.folder"), text("app.title"), JOptionPane.PLAIN_MESSAGE, null, options.toArray(), folder);
        if (chosen != null) navigate(chosen.toString());
    }
    private void refresh(boolean preserveSelection) {
        String keep = preserveSelection ? selectedPath : ""; long generation = ++listingGeneration; ++detailGeneration;
        String requested = folder; status.setText(text("busy"));
        new SwingWorker<List<FileItem>, Void>() {
            protected List<FileItem> doInBackground() throws Exception { return files.list(requested); }
            protected void done() {
                if (generation != listingGeneration || !isDisplayable()) return;
                try {
                    List<FileItem> items = get(); model.setItems(items); breadcrumb.setText("data/workspace" + (folder.isEmpty() ? "" : "/" + folder));
                    updatingFilters = true; Object previous = extensions.getSelectedItem(); extensions.removeAllItems(); extensions.addItem(text("filter.all"));
                    items.stream().filter(i -> !i.directory()).map(i -> Dictionary.extension(i.name())).filter(s -> !s.isEmpty()).distinct().sorted().forEach(extensions::addItem);
                    if (previous != null) extensions.setSelectedItem(previous); updatingFilters = false;
                    if (files.settings().preference().equals("large")) sorter.setSortKeys(List.of(new RowSorter.SortKey(2, SortOrder.DESCENDING)));
                    filter(); updateCounts(); status.setText(files.readOnly() ? Messages.error(files.warning()) : text("ready"));
                    if (!keep.isEmpty()) for (int r = 0; r < model.getRowCount(); r++) if (model.item(r).path().equals(keep)) { int view = table.convertRowIndexToView(r); if (view >= 0) table.setRowSelectionInterval(view, view); }
                } catch (Exception e) { showException(e); }
            }
        }.execute();
    }
    private void filter() {
        if (updatingFilters) return;
        String query = search.getText().toLowerCase(Locale.ROOT); String extension = Objects.toString(extensions.getSelectedItem(), ""); int state = states.getSelectedIndex();
        sorter.setRowFilter(new RowFilter<>() {
            public boolean include(Entry<? extends FileTableModel, ? extends Integer> entry) {
                FileItem item = model.item(entry.getIdentifier());
                return item.name().toLowerCase(Locale.ROOT).contains(query) && (extensions.getSelectedIndex() <= 0 || Dictionary.extension(item.name()).equals(extension))
                    && (state <= 0 || item.entry().category() == Category.values()[state - 1]) && (sizes.getSelectedIndex() == 0 || item.size() >= 1048576);
            }
        }); updateSelection();
    }
    private void updateSelection() { long bytes = Arrays.stream(table.getSelectedRows()).map(table::convertRowIndexToModel).mapToLong(r -> model.item(r).size()).sum(); selection.setText(text("selection.count", table.getRowCount(), table.getSelectedRowCount(), Messages.bytes(bytes))); }
    private void updateCounts() {
        for (var zone : zones.entrySet()) {
            List<Domain.Entry> entries = files.entries().values().stream().filter(e -> e.category() == zone.getKey() && e.operation() != Operation.COMPLETED).toList();
            zone.getValue().updateCount(entries.size(), entries.stream().filter(e -> e.fingerprint() != null).mapToLong(e -> e.fingerprint().size()).sum());
        }
    }
    private void showHover() {
        if (hoverRow < 0 || hoverRow >= table.getRowCount()) return;
        FileItem item = model.item(table.convertRowIndexToModel(hoverRow)); RiskEngine.Assessment assessment = risk.assess(item, files.settings());
        hover.setText(item.name() + " · " + text("guidance." + assessment.guidance()) + " · " + assessment.type());
    }
    private void showSelected() {
        int row = table.getSelectedRow(); long generation = ++detailGeneration;
        if (detailJob != null) detailJob.cancel(true);
        if (row < 0) { selectedPath = ""; details.setText(text("detail.empty")); return; }
        FileItem item = model.item(table.convertRowIndexToModel(row)); selectedPath = item.path();
        String meta = text("detail.path") + ": " + item.path() + "\n" + text("column.size") + ": " + Messages.bytes(item.size()) + "\n" + text("column.state") + ": " + text("category." + item.entry().category()) + " / " + text("operation." + item.entry().operation()) + "\n\n";
        RiskEngine.Assessment assessment = risk.assess(item, files.settings()); String base = meta + formatAssessment(assessment);
        details.setText(base + "\n\n" + text("detail.loading")); details.setCaretPosition(0);
        if (!item.entry().error().isEmpty()) { details.setText(base + "\n\n" + Messages.error(item.entry().error())); return; }
        if (item.directory()) { details.setText(base); return; }
        detailJob = analyzer.submit(() -> {
            String result;
            try {
                Fingerprint before = Fingerprint.capture(files.policy(), item.path());
                if (before.size() != item.size() || java.time.Instant.parse(before.modified()).toEpochMilli() != item.modified()) throw new Failure("CHANGED");
                SemanticAnalyzer.Result match = semantic.analyze(Dictionary.query(item.path()));
                if (!Fingerprint.capture(files.policy(), item.path()).equals(before)) throw new Failure("CHANGED");
                result = base + "\n\n" + text("detail.semantic") + "\n" + match.display() + "\n" + text("detail.semanticNote");
            } catch (Exception e) { result = base + "\n\n" + text("detail.changed") + "\n" + Messages.error(Failure.code(e)); }
            String rendered = result;
            SwingUtilities.invokeLater(() -> { if (generation == detailGeneration && selectedPath.equals(item.path())) { details.setText(rendered); details.setCaretPosition(0); } });
        });
    }
    private String formatAssessment(RiskEngine.Assessment a) {
        return text("detail.guidance") + ": " + text("guidance." + a.guidance()) + "\n" + text("detail.type") + ": " + a.type() + "\n\n" + text("detail.use") + "\n" + a.use() + "\n\n" + text("detail.folder") + "\n" + a.folder() + "\n\n" + text("detail.impact") + "\n" + a.impact() + "\n\n" + text("detail.evidence") + "\n" + a.evidence();
    }
    private void classify(List<String> paths, Category category, boolean confirmed) {
        if (paths.isEmpty()) { JOptionPane.showMessageDialog(this, text("dialog.noSelection")); return; }
        work(() -> files.classify(paths, category, confirmed), results -> { showResults(results); refresh(true); });
    }
    private void unprotect() {
        List<String> selected = model.selectedPaths(table); if (selected.isEmpty()) return;
        if (JOptionPane.showConfirmDialog(this, text("dialog.unprotect"), text("nav.unprotect"), JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) classify(selected, Category.NONE, true);
    }
    private void settings() {
        if (busy) return; Settings settings = SettingsDialog.show(this, files.settings());
        if (settings != null) work(() -> { files.saveSettings(settings); return settings; }, result -> refresh(true));
    }
    private void showQueue() {
        if (busy) return;
        List<String> queued = files.queued(); if (queued.isEmpty()) { JOptionPane.showMessageDialog(this, text("queue.empty")); return; }
        JDialog dialog = new JDialog(this, text("queue.title"), true); dialog.setSize(780, 480); dialog.setLocationRelativeTo(this);
        JList<String> list = new JList<>(queued.toArray(String[]::new)); list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION); list.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12)); dialog.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel buttons = new JPanel(); JButton cancel = button("queue.cancel", () -> { List<String> paths = list.getSelectedValuesList(); dialog.dispose(); work(() -> files.cancelQueue(paths), r -> { showResults(r); refresh(true); }); });
        buttons.add(cancel); buttons.add(button("queue.preflight", () -> { dialog.dispose(); preflight(); })); buttons.add(button("dialog.close", dialog::dispose)); dialog.add(buttons, BorderLayout.SOUTH); dialog.setVisible(true);
    }
    private void preflight() {
        work(deletion::preflight, approval -> {
            StringBuilder preview = new StringBuilder(text("queue.finalIntro", approval.accepted().size(), Messages.bytes(approval.bytes())));
            for (var row : approval.accepted().entrySet()) {
                String name = Path.of(row.getKey()).getFileName().toString(); FileItem item = new FileItem(row.getKey(), name, false, row.getValue().size(), 0, files.entry(row.getKey()));
                RiskEngine.Assessment a = risk.assess(item, files.settings());
                preview.append(row.getKey()).append("  |  ").append(Messages.bytes(row.getValue().size())).append("  |  ").append(text("guidance." + a.guidance())).append('\n').append(a.impact()).append('\n');
            }
            preview.append('\n').append(text("queue.warning")).append('\n').append(text("queue.excluded"));
            approval.excluded().forEach(o -> preview.append(o.path()).append(" : ").append(Messages.error(o.code())).append('\n'));
            JTextArea area = textArea(preview.toString()); JScrollPane scroll = new JScrollPane(area); scroll.setPreferredSize(new Dimension(820, 470));
            if (approval.accepted().isEmpty()) { JOptionPane.showMessageDialog(this, scroll, text("queue.noneValid"), JOptionPane.WARNING_MESSAGE); deletion.cancel(approval); return; }
            int chosen = JOptionPane.showOptionDialog(this, scroll, text("queue.finalTitle"), JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, new String[]{text("queue.approve"), text("dialog.cancel")}, text("dialog.cancel"));
            if (chosen != 0) { deletion.cancel(approval); return; }
            work(() -> deletion.execute(approval), results -> { showResults(results); refresh(true); });
        });
    }
    private void showResults(List<Outcome> results) {
        StringBuilder message = new StringBuilder();
        for (Outcome result : results) message.append(result.success() ? "✓ " : "! ").append(result.path()).append(" : ").append(Messages.error(result.code())).append('\n');
        long moved = results.stream().filter(Outcome::success).mapToLong(Outcome::bytes).sum();
        boolean trash = results.stream().anyMatch(o -> files.entry(o.path()).operation() == Operation.COMPLETED);
        if (trash) message.append('\n').append(text("queue.summary", results.stream().filter(Outcome::success).count(), results.stream().filter(o -> !o.success()).count(), Messages.bytes(moved)));
        JScrollPane scroll = new JScrollPane(textArea(message.toString())); scroll.setPreferredSize(new Dimension(700, 260)); JOptionPane.showMessageDialog(this, scroll, text("dialog.results"), JOptionPane.INFORMATION_MESSAGE);
    }
    private void showHistory() {
        StringBuilder content = new StringBuilder(text("history.header") + "\n\n"); List<History> history = new ArrayList<>(files.history()); Collections.reverse(history);
        for (History h : history) content.append(h.time()).append(" | ").append(h.path()).append(" | ").append(text("history." + h.action())).append(" | ").append(Messages.error(h.result())).append(" | ").append(Messages.bytes(h.bytes())).append('\n');
        if (history.isEmpty()) content.append(text("history.empty")); JScrollPane scroll = new JScrollPane(textArea(content.toString())); scroll.setPreferredSize(new Dimension(1000, 450)); JOptionPane.showMessageDialog(this, scroll, text("history.title"), JOptionPane.PLAIN_MESSAGE);
    }
    private JTextArea textArea(String value) { JTextArea area = new JTextArea(value); area.setEditable(false); area.setLineWrap(true); area.setWrapStyleWord(true); area.setMargin(new Insets(12, 12, 12, 12)); area.setCaretPosition(0); return area; }
    private <T> void work(Callable<T> job, Consumer<T> done) {
        if (busy) return; busy = true; table.setEnabled(false); status.setText(text("busy"));
        new SwingWorker<T, Void>() {
            protected T doInBackground() throws Exception { return job.call(); }
            protected void done() { busy = false; table.setEnabled(true); status.setText(text("ready")); try { done.accept(get()); } catch (Exception e) { showException(e); } }
        }.execute();
    }
    private void showException(Exception exception) { Throwable cause = exception instanceof ExecutionException ? exception.getCause() : exception; showError(cause instanceof Exception e ? Failure.code(e) : "IO_ERROR"); }
    private void showError(String code) { status.setText(Messages.error(code)); JOptionPane.showMessageDialog(this, Messages.error(code), text("dialog.error"), JOptionPane.ERROR_MESSAGE); }
    private final class RowRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus, int row, int column) {
            super.getTableCellRendererComponent(t, value, selected, focus, row, column); setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 8));
            FileItem item = model.item(t.convertRowIndexToModel(row));
            if (value instanceof Long size) setText(item.directory() ? "—" : Messages.bytes(size));
            if (value instanceof Date date) setText(date.getTime() == 0 ? "—" : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(date));
            if (column == 0 && item.directory()) setText("▸ " + item.name());
            if (selected) { setBackground(new Color(52, 101, 156)); setForeground(Color.WHITE); }
            else if (item.entry().category() == Category.NEEDED) { setBackground(new Color(63, 77, 92)); setForeground(Color.WHITE); }
            else { setBackground(row == hoverRow ? new Color(229, 240, 248) : row % 2 == 0 ? Color.WHITE : new Color(248, 250, 252)); setForeground(new Color(39, 52, 68)); }
            return this;
        }
    }
}
