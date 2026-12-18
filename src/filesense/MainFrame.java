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
import static filesense.Style.*;

public final class MainFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private final FileService files;
    private final RiskEngine risk;
    private final DeleteService deletion;
    private final FileTableModel model = new FileTableModel();
    private final JTable table = new FileDragTable(model, this, () -> this.zones.values());
    private final TableRowSorter<FileTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField();
    private final JLabel empty = label(text("ui.noResults"),14,false,MUTED);
    private JButton backButton, upButton, setup, queueButton;
    private final JComboBox<String> extensions = new JComboBox<>();
    private final JComboBox<String> states = new JComboBox<>();
    private final JComboBox<String> sizes = new JComboBox<>(new String[]{text("filter.size"), text("filter.large")});
    private final PreviewPane preview;
    private final JLabel impact = label("",12,true,MUTED);
    private final JLabel advice = label("",12,true,INK);
    private final JButton similar = Style.button("versions.title","copy",Tone.QUIET,this::compareSelected);
    private final JButton undo = Style.tool("undo.tip","reset",this::undoLast);
    private List<FileItem> related = List.of();
    private JPanel toast;
    private final javax.swing.Timer toastTimer = new javax.swing.Timer(4800,e->hideToast());
    private final GuideText summary = new GuideText();
    private final JLabel origin = new JLabel(text("guide.privacy"));
    private final Dictionary dictionary;
    private volatile QwenGuide qwen;
    private final JTextArea details = new JTextArea();
    private final JLabel hover = new JLabel(text("hover.empty"));
    private final JLabel breadcrumb = new JLabel(), parentPath = new JLabel();
    private final JLabel status = new JLabel(text("ready"));
    private final JLabel selection = new JLabel();
    private final JLabel timing = label("",12,false,MUTED);
    private volatile InferencePlan plan;
    private int modelGeneration;
    private Future<?> warmup;
    private final javax.swing.Timer idle = new javax.swing.Timer(850, e -> prepareNext());
    private final JLabel modelStatus = new JLabel(text("semantic.loading"));
    private final Map<Category, DropZonePanel> zones = new EnumMap<>(Category.class);
    private final Object dragOwner = new Object();
    private final Deque<String> back = new ArrayDeque<>();
    private String folder, displayedFolder;
    private String selectedPath = "";
    private long listingGeneration;
    private long detailGeneration;
    private int hoverRow = -1;
    private boolean updatingFilters;
    private boolean busy;
    private final javax.swing.Timer hoverTimer;
    private final ExecutorService analyzer = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "filesense-analysis"); t.setDaemon(true); return t; });
    private Future<?> detailJob;
    private volatile SemanticAnalyzer semantic = SemanticAnalyzer.unavailable();
    private final Path project;

    public MainFrame(Path project, FileService files, Dictionary dictionary) {
        this(project,files,dictionary,null);
    }

    MainFrame(Startup ready) {
        this(ready.project(),ready.files(),ready.dictionary(),ready);
    }

    private MainFrame(Path project, FileService files, Dictionary dictionary, Startup ready) {
        super(text("app.title")); this.dictionary = dictionary; this.project = project; this.files = files; risk = new RiskEngine(dictionary); deletion = new DeleteService(files);
        folder = displayedFolder = files.initialFolder();
        preview = new PreviewPane(files.policy());
        toastTimer.setRepeats(false);
        getRootPane().registerKeyboardAction(e->undoLast(),KeyStroke.getKeyStroke("control Z"),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(Math.min(1000,screen.width),Math.min(680,screen.height)));
        setSize(Math.min(screen.width,1360),Math.min(screen.height,910));
        setLocationRelativeTo(null);
        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(BG);
        setContentPane(content);
        content.add(header(),BorderLayout.NORTH);
        JPanel center = clear(new BorderLayout(18,0));
        center.setBorder(BorderFactory.createEmptyBorder(18,24,0,24));
        center.add(explorer(),BorderLayout.CENTER);
        center.add(dropZones(),BorderLayout.EAST);
        content.add(center,BorderLayout.CENTER);
        JPanel bottom = clear(new BorderLayout(14,0));
        bottom.setBorder(BorderFactory.createEmptyBorder(10,26,12,26));
        for (JLabel info : List.of(status,hover,modelStatus)) {
            info.setFont(font(12,false));
            info.setForeground(MUTED);
        }
        bottom.add(status,BorderLayout.WEST);
        bottom.add(hover,BorderLayout.CENTER);
        bottom.add(modelStatus,BorderLayout.EAST);
        content.add(bottom,BorderLayout.SOUTH);
        hoverTimer = new javax.swing.Timer(220, e -> showHover()); hoverTimer.setRepeats(false);
        table.addMouseMotionListener(new MouseMotionAdapter() { @Override public void mouseMoved(MouseEvent e) { int row = table.rowAtPoint(e.getPoint()); if (hoverRow != row) { hoverRow = row; hoverTimer.restart(); table.repaint(); } } });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseExited(MouseEvent e) { hoverTimer.stop(); hoverRow = -1; hover.setText(text("hover.empty")); table.repaint(); }
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) openSelectedFolder(); }
        });
        idle.setRepeats(false);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                hideToast();
                preview.select(null);
                ++modelGeneration;
                ++detailGeneration;
                ++listingGeneration;
                cancelAnalysis();
                analyzer.submit(MainFrame.this::closeModels);
                analyzer.shutdown();
            }
        });
        if (ready == null) {
            configureModels(InferencePlan.Hardware.detect().resolve(files.settings().performance()));
            refresh(false);
        } else {
            plan = ready.plan();
            semantic = ready.models().semantic();
            qwen = ready.models().qwen();
            updateModelStatus();
            showItems(ready.items(), "");
        }
        if (files.readOnly()) addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) { showError(files.warning()); }
        });
    }

    private void cancelAnalysis() {
        idle.stop();
        if (warmup != null) warmup.cancel(true);
        if (detailJob != null) detailJob.cancel(true);
        timing.setText("");
    }

    private void closeModels() {
        semantic.close();
        semantic = SemanticAnalyzer.unavailable();
        if (qwen != null) qwen.close();
        qwen = null;
    }

    // Model lifetime and inference share one executor. Never close a session during a run.
    private void configureModels(InferencePlan next) {
        if (next.equals(plan)) {
            updateModelStatus();
            return;
        }
        int token = ++modelGeneration;
        ++detailGeneration;
        cancelAnalysis();
        modelStatus.setIcon(null);
        modelStatus.setToolTipText(null);
        modelStatus.setText(text(plan == null ? "semantic.loading" : "perf.reloading"));
        plan = next;
        analyzer.submit(() -> {
            closeModels();
            var models = Startup.Models.open(project.resolve("models"),dictionary,next,phase -> {});
            semantic = models.semantic();
            qwen = models.qwen();
            SwingUtilities.invokeLater(() -> {
                if (isDisplayable() && token == modelGeneration) updateModelStatus();
            });
        });
    }

    // One speculative topic only. Never publish a background result as a user selection.
    private void prepareNext() {
        int current = table.getSelectedRow();
        if (!isDisplayable() || !plan.prefetch() || qwen == null || busy || table.getSelectedRowCount()!=1
            || current < 0 || current+1 >= table.getRowCount()) return;
        FileItem item = model.item(table.convertRowIndexToModel(current+1));
        if (item.directory() || item.size()==0 || !item.entry().error().isEmpty() || !QwenGuide.meaningful(item.name())) return;
        String family = dictionary.byExtension(Dictionary.extension(item.name())).map(Dictionary.Definition::id).orElse("unknown");
        if (FileGuide.options(family).size()<2) return;
        warmup = analyzer.submit(() -> {
            try {
                var check = FormatCheck.inspect(files.policy(),item.path());
                if (!Thread.currentThread().isInterrupted() && !check.conflict() && check.status()!=FormatCheck.Status.EMPTY
                    && qwen != null) qwen.predict(item.name(),family);
            } catch (Exception | LinkageError ignored) {
                // Speculative work must not block a normal, verified selection.
            }
        });
    }

    private JPanel header() {
        var logo = new Brand();
        setIconImage(logo.windowIcon());
        JPanel bar = new JPanel(new BorderLayout(16,0));
        bar.setBackground(WHITE);
        bar.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0,LINE),
            BorderFactory.createEmptyBorder(9,24,9,20)));
        JLabel wordmark = new JLabel(logo);
        wordmark.getAccessibleContext().setAccessibleName("FileSense");
        bar.add(wordmark,BorderLayout.WEST);
        JPanel tools = row(FlowLayout.RIGHT,5);
        tools.setBorder(BorderFactory.createEmptyBorder(9,0,0,0));
        tools.add(Style.button("dashboard.title","chart",Tone.QUIET,()->openDrawer(null)));
        tools.add(Style.button("nav.history","history",Tone.QUIET,this::showHistory));
        tools.add(Style.button("nav.settings","settings",Tone.QUIET,this::settings));
        queueButton = Style.button("nav.queue","trash",Tone.OUTLINE,this::showQueue);
        tools.add(queueButton);
        tools.add(Style.button("nav.duplicates","copy",Tone.PRIMARY,() -> {
            if (!busy) new DuplicateDialog(this,files,displayedFolder,this::revealDuplicate).showResults();
        }));
        bar.add(tools,BorderLayout.EAST);
        return bar;
    }

    private JPanel explorer() {
        JPanel panel = clear(new BorderLayout());
        JPanel top = clear(new BorderLayout(0,10));
        JPanel path = clear(new BorderLayout(10,0));
        JPanel nav = row(FlowLayout.LEFT,2);
        backButton = tool("nav.back","back",() -> {
            if (!busy && !back.isEmpty()) { folder = back.pop(); refresh(false); }
        });
        upButton = tool("nav.up","up",() -> {
            navigate(parentOf(folder));
        });
        nav.add(backButton);
        nav.add(upButton);
        nav.add(tool("nav.refresh","refresh",() -> refresh(true)));
        path.add(nav,BorderLayout.WEST);
        breadcrumb.setFont(font(16,true));
        breadcrumb.setForeground(INK);
        breadcrumb.setIcon(new Glyph("path",19,BLUE));
        breadcrumb.setIconTextGap(10);
        breadcrumb.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0,1,0,0,LINE),BorderFactory.createEmptyBorder(0,14,0,0)));
        JPanel location = clear(new BorderLayout(12,0));
        location.add(breadcrumb,BorderLayout.WEST);
        parentPath.setFont(font(12,false));
        parentPath.setForeground(MUTED);
        location.add(parentPath,BorderLayout.CENTER);
        path.add(location,BorderLayout.CENTER);
        path.add(Style.button("nav.folder","down",Tone.QUIET,this::chooseFolder),BorderLayout.EAST);
        top.add(path,BorderLayout.NORTH);
        JPanel filters = clear(new BorderLayout(10,0));
        search.putClientProperty("JTextField.placeholderText",text("search.hint"));
        search.setToolTipText(text("search.hint")+"   Ctrl + F");
        search.putClientProperty("JTextField.leadingIcon",new Glyph("search",17,MUTED));
        search.putClientProperty("JTextField.showClearButton",true);
        search.putClientProperty("JTextField.padding",new Insets(1,5,1,4));
        search.getAccessibleContext().setAccessibleName(text("search.hint"));
        filters.add(search,BorderLayout.CENTER);
        JPanel choices = row(FlowLayout.RIGHT,7);
        extensions.addItem(text("filter.all"));
        states.addItem(text("filter.state"));
        for (Category category : Category.values()) states.addItem(text("category."+category));
        for (JComboBox<String> box : List.of(extensions,states,sizes)) {
            box.setPreferredSize(new Dimension(box == states ? 134 : 115,36));
            box.setMaximumRowCount(14);
            box.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            box.getAccessibleContext().setAccessibleName(box.getItemAt(0));
            choices.add(box);
        }
        filters.add(choices,BorderLayout.EAST);
        top.add(filters,BorderLayout.SOUTH);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("control F"),"find");
        getRootPane().getActionMap().put("find",new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { search.requestFocusInWindow(); search.selectAll(); }
        });
        search.getDocument().addDocumentListener(new DocumentListener() { public void insertUpdate(DocumentEvent e) { filter(); } public void removeUpdate(DocumentEvent e) { filter(); } public void changedUpdate(DocumentEvent e) { filter(); } });
        extensions.addActionListener(e -> filter()); states.addActionListener(e -> filter()); sizes.addActionListener(e -> filter());
        table.setRowSorter(sorter); table.setRowHeight(40); table.setFont(font(14,false)); table.setShowGrid(false); table.setIntercellSpacing(new Dimension(0, 0)); table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION); table.getTableHeader().setReorderingAllowed(false); table.getTableHeader().setPreferredSize(new Dimension(0, 36));
        table.getTableHeader().setFont(font(12,true));
        TableCellRenderer headerRenderer = table.getTableHeader().getDefaultRenderer();
        table.getTableHeader().setDefaultRenderer((grid,value,chosen,focus,row,col) -> {
            Component component = headerRenderer.getTableCellRendererComponent(grid,value,chosen,focus,row,col);
            if (component instanceof JLabel label) label.setHorizontalAlignment(SwingConstants.LEFT);
            return component;
        });
        table.setDefaultRenderer(String.class, new RowRenderer()); table.setDefaultRenderer(Long.class, new RowRenderer()); table.setDefaultRenderer(Date.class, new RowRenderer());
        int[] widths = {275,85,90,168,145};
        int[] minimums = {136,62,73,150,114};
        for (int i=0;i<widths.length;i++) {
            var column = table.getColumnModel().getColumn(i);
            column.setMinWidth(minimums[i]);
            column.setPreferredWidth(widths[i]);
        }
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) { updateSelection(); showSelected(); } });
        table.setTransferHandler(new TransferHandler() {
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
        Card listing = new Card(new BorderLayout(0,11),14,17);
        listing.add(top,BorderLayout.NORTH);
        JPanel view = clear(new BorderLayout());
        empty.setHorizontalAlignment(SwingConstants.CENTER);
        empty.setBorder(BorderFactory.createEmptyBorder(8,0,0,0));
        empty.setVisible(false);
        view.add(scroll(table),BorderLayout.CENTER);
        view.add(empty,BorderLayout.SOUTH);
        listing.add(view,BorderLayout.CENTER);
        JPanel tableFooter = clear(new BorderLayout());
        tableFooter.setBorder(BorderFactory.createMatteBorder(1,0,0,0,LINE));
        selection.setForeground(MUTED);
        tableFooter.add(selection,BorderLayout.CENTER);
        JPanel actions = row(FlowLayout.RIGHT,4);
        similar.setVisible(false);
        actions.add(similar);
        actions.add(undo);
        actions.add(Style.button("nav.reset","",Tone.QUIET,() -> classify(model.selectedPaths(table),Category.NONE,false)));
        actions.add(Style.button("nav.unprotect","lock",Tone.QUIET,this::unprotect));
        tableFooter.add(actions,BorderLayout.EAST);
        listing.add(tableFooter,BorderLayout.SOUTH);
        JPanel guide = guidePanel();
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT,listing,guide);
        split.setBorder(null);
        split.setBackground(BG);
        split.setDividerSize(15);
        split.setResizeWeight(.88);
        split.setContinuousLayout(true);
        listing.setMinimumSize(new Dimension(0,265));
        guide.setMinimumSize(new Dimension(0,155));
        split.setDividerLocation(Math.max(265,getHeight()-465));
        panel.add(split);
        return panel;
    }

    private JPanel guidePanel() {
        details.setEditable(false);
        details.setBackground(WHITE);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setMargin(new Insets(8,2,4,6));
        details.setFont(font(13,false));
        details.setForeground(INK);
        summary.display(text("guide.empty"),false);
        details.setText(text("detail.empty"));
        origin.setForeground(MUTED);
        origin.setFont(font(12,false));
        origin.setBorder(BorderFactory.createEmptyBorder(7,2,2,0));
        JPanel easy = clear(new BorderLayout());
        JPanel metrics = clear(new BorderLayout(10,0));
        metrics.add(origin,BorderLayout.CENTER);
        timing.setBorder(BorderFactory.createEmptyBorder(7,0,2,2));
        timing.setToolTipText(text("perf.note"));
        metrics.add(timing,BorderLayout.EAST);
        JPanel info=clear(new BorderLayout(0,4));
        JPanel badges=row(FlowLayout.LEFT,8);
        impact.setBorder(BorderFactory.createEmptyBorder(4,9,4,9));
        impact.setOpaque(true);
        badges.add(impact);
        badges.add(advice);
        impact.setVisible(false);
        advice.setVisible(false);
        info.add(metrics,BorderLayout.NORTH);
        info.add(badges);
        easy.add(info,BorderLayout.NORTH);
        var guideScroll = scroll(summary);
        guideScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        easy.add(guideScroll,BorderLayout.CENTER);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(text("guide.simple"),easy);
        tabs.addTab(text("preview.title"),preview);
        tabs.addTab(text("guide.detail"),scroll(details));
        tabs.addChangeListener(e->preview.active(tabs.getSelectedComponent()==preview));
        tabs.setFont(font(13,true));
        tabs.setBackground(WHITE);
        JLabel heading = label(text("ui.guide"),16,true,INK);
        heading.setIcon(new Glyph("spark",20,BLUE));
        heading.setIconTextGap(8);
        heading.setBorder(BorderFactory.createEmptyBorder(0,0,0,15));
        tabs.putClientProperty("JTabbedPane.leadingComponent",heading);
        setup = Style.button("ui.setup","settings",Tone.QUIET,this::settings);
        setup.setVisible(!files.settings().configured());
        JPanel end = row(FlowLayout.RIGHT,0);
        end.add(setup);
        tabs.putClientProperty("JTabbedPane.trailingComponent",end);
        Card card = new Card(new BorderLayout(),12,19);
        card.add(tabs);
        return card;
    }

    private JPanel dropZones() {
        JPanel rail = clear(new BorderLayout(0,14));
        rail.setPreferredSize(new Dimension(290,0));
        JLabel title = label(text("ui.classify"),18,true,INK);
        JLabel hint = label(text("ui.drop"),13,false,MUTED);
        JPanel caption = clear(new BorderLayout(0,4));
        caption.setBorder(BorderFactory.createEmptyBorder(2,4,0,0));
        caption.add(title,BorderLayout.NORTH);
        caption.add(hint);
        rail.add(caption,BorderLayout.NORTH);
        JPanel boxes = clear(new GridLayout(3,1,0,13));
        Color[] colors = { RED, AMBER, GREEN };
        int index = 0;
        for (Category c : List.of(Category.DELETE,Category.UNKNOWN,Category.NEEDED)) {
            DropZonePanel zone = new DropZonePanel(c,colors[index++],dragOwner,paths -> classify(paths,c,false),
                () -> classify(model.selectedPaths(table),c,false),()->openDrawer(c));
            zones.put(c,zone);
            boxes.add(zone);
        }
        rail.add(boxes);
        return rail;
    }
    private JButton button(String key, Runnable action) {
        return Style.button(key,"",key.equals("queue.preflight") ? Tone.PRIMARY : Tone.OUTLINE,action);
    }
    private void navigate(String target) { if (busy || target.equals(folder)) return; back.push(folder); folder = target; refresh(false); }
    private void openSelectedFolder() { int row = table.getSelectedRow(); if (row < 0) return; FileItem item = model.item(table.convertRowIndexToModel(row)); if (item.directory()) navigate(item.path()); }
    private String parentOf(String key) {
        if (key.isEmpty()) return key;
        Path parent = Path.of(key).getParent();
        if (parent == null) return files.policy() instanceof LocalPaths ? key : "";
        return parent.toString().replace('\\','/');
    }
    private void chooseFolder() {
        if (busy) return;
        try {
            JFileChooser chooser = new JFileChooser(files.policy().resolve(displayedFolder).toFile());
            chooser.setDialogTitle(text("nav.folder"));
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            chooser.setAcceptAllFileFilterUsed(false);
            chooser.setMultiSelectionEnabled(false);
            if (chooser.showDialog(this,text("nav.open"))==JFileChooser.APPROVE_OPTION)
                navigate(files.policy().relative(chooser.getSelectedFile().toPath()));
        } catch (Exception e) { showException(e); }
    }
    private void revealDuplicate(String path) {
        String parent = parentOf(path);
        if (!folder.equals(parent)) back.push(folder);
        folder = parent;
        updatingFilters = true;
        search.setText("");
        extensions.setSelectedIndex(0);
        states.setSelectedIndex(0);
        sizes.setSelectedIndex(0);
        updatingFilters = false;
        selectedPath = path;
        refresh(true);
    }

    private void refresh(boolean preserveSelection) {
        ((FileDragTable)table).cancelDrag();
        cancelAnalysis();
        hoverRow = -1;
        hover.setText("");
        String keep = preserveSelection ? selectedPath : ""; long generation = ++listingGeneration; ++detailGeneration;
        String requested = folder; status.setText(text("busy"));
        table.setEnabled(false);
        new SwingWorker<List<FileItem>, Void>() {
            protected List<FileItem> doInBackground() throws Exception { return files.list(requested); }
            protected void done() {
                if (generation != listingGeneration || !isDisplayable()) return;
                table.setEnabled(!busy);
                try {
                    showItems(get(),keep);
                } catch (Exception e) {
                    folder = displayedFolder;
                    if (!back.isEmpty() && back.peek().equals(folder)) back.pop();
                    backButton.setEnabled(!back.isEmpty());
                    showException(e);
                }
            }
        }.execute();
    }
    private void showItems(List<FileItem> items, String keep) {
        ((FileDragTable)table).cancelDrag();
        if (!folder.equals(displayedFolder)) {
            updatingFilters = true;
            search.setText("");
            extensions.setSelectedIndex(0);
            states.setSelectedIndex(0);
            sizes.setSelectedIndex(0);
            updatingFilters = false;
        }
        displayedFolder = folder;
        model.setItems(items);
        Path path = Path.of(folder);
        String name = path.getFileName()==null ? path.toString() : path.getFileName().toString();
        if (folder.equals(files.initialFolder()) && name.equalsIgnoreCase("Downloads")) name = text("nav.downloads");
        if (name.codePointCount(0,name.length())>22) name = name.substring(0,name.offsetByCodePoints(0,18))+"\u2026";
        breadcrumb.setText(name.isEmpty() ? text("ui.root") : name);
        parentPath.setText(path.getParent()==null ? "" : path.getParent().toString());
        parentPath.setToolTipText(path.toString());
        breadcrumb.setToolTipText(path.toString());
        backButton.setEnabled(!back.isEmpty());
        upButton.setEnabled(!parentOf(folder).equals(folder));
        updatingFilters = true; Object previous = extensions.getSelectedItem(); extensions.removeAllItems(); extensions.addItem(text("filter.all"));
        items.stream().filter(i -> !i.directory()).map(i -> Dictionary.extension(i.name())).filter(s -> !s.isEmpty()).distinct().sorted().forEach(extensions::addItem);
        if (previous != null) extensions.setSelectedItem(previous); updatingFilters = false;
        if (files.settings().preference().equals("large")) sorter.setSortKeys(List.of(new RowSorter.SortKey(2, SortOrder.DESCENDING)));
        filter(); updateCounts();
        status.setText(files.readOnly() ? Messages.error(files.warning()) : text("ready"));
        if (!keep.isEmpty()) {
            for (int r = 0; r < model.getRowCount(); r++) {
                if (!model.item(r).path().equals(keep)) continue;
                int view = table.convertRowIndexToView(r);
                if (view >= 0) {
                    table.setRowSelectionInterval(view, view);
                    table.scrollRectToVisible(table.getCellRect(view, 0, true));
                }
                break;
            }
        }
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
    private void updateSelection() { empty.setVisible(table.getRowCount()==0); long bytes = Arrays.stream(table.getSelectedRows()).map(table::convertRowIndexToModel).mapToLong(r -> model.item(r).size()).sum(); selection.setText(text("selection.count", table.getRowCount(), table.getSelectedRowCount(), Messages.bytes(bytes))); }
    private void updateCounts() {
        undo.setEnabled(files.canUndo());
        int count = files.queued().size();
        queueButton.setText(count == 0 ? text("nav.queue") : text("ui.queued",count));
        for (var zone : zones.entrySet()) {
            List<Domain.Entry> entries = files.entries().values().stream().filter(e -> e.category() == zone.getKey() && e.operation() != Operation.COMPLETED).toList();
            zone.getValue().updateCount(entries.size(), entries.stream().filter(e -> e.fingerprint() != null).mapToLong(e -> e.fingerprint().size()).sum());
        }
    }
    private void showHover() {
        if (hoverRow < 0 || hoverRow >= table.getRowCount()) { hover.setText(""); return; }
        FileItem item = model.item(table.convertRowIndexToModel(hoverRow)); RiskEngine.Assessment assessment = risk.assess(item, files.settings());
        hover.setText(item.name() + " · " + assessment.type() + " · " + text("format.hover"));
    }
    private void updateModelStatus() {
        modelStatus.setIcon(new Glyph("dot",13,qwen != null && semantic.available() ? GREEN : AMBER));
        String mode = files.settings().performance() == Performance.AUTO ? text("perf.active",plan.display()) : plan.display();
        modelStatus.setToolTipText(plan.describe() + "   ·   " + text("perf.hint." + plan.mode()));
        modelStatus.setText(text("perf.status", mode, text(qwen == null ? "guide.off" : "guide.on"),
            text(semantic.available() ? "guide.on" : "guide.off")));
    }

    private void displayGuide(String message, String label) {
        boolean warning = label.equals("format.flag") || label.equals("format.notopic");
        summary.display(message,warning);
        origin.setForeground(warning ? RED : label.equals("guide.ai") ? BLUE : MUTED);
        origin.setText(text(label));
    }

    private void showSelected() {
        int row = table.getSelectedRow(); long generation = ++detailGeneration;
        preview.select(null);
        impact.setVisible(false);
        advice.setVisible(false);
        related = List.of();
        similar.setVisible(false);
        cancelAnalysis();
        if (row < 0 || table.getSelectedRowCount() != 1) {
            selectedPath = "";
            String message = row < 0 ? text("guide.empty") : text("guide.multi", table.getSelectedRowCount());
            details.setText(message);
            displayGuide(message, "guide.privacy");
            return;
        }
        FileItem item = model.item(table.convertRowIndexToModel(row)); selectedPath = item.path();
        String meta = text("detail.path") + ": " + item.path() + "\n" + text("column.size") + ": " + Messages.bytes(item.size()) + "\n" + text("column.state") + ": " + text("category." + item.entry().category()) + " / " + text("operation." + item.entry().operation()) + "\n\n";
        Settings profile = files.settings();
        RiskEngine.Assessment assessment = risk.assess(item, profile); String base = meta + formatAssessment(assessment);
        details.setText(meta + text("detail.loading")); details.setCaretPosition(0);
        if (!item.entry().error().isEmpty() || item.directory()) {
            details.setText(base);
            displayGuide(item.directory() ? text("rule.folder.role") + "\n" + text("rule.folder.impact")
                : Messages.error(item.entry().error()), "guide.privacy");
            return;
        }
        preview.select(item);
        List<FileItem> neighbors=model.items();
        var classified=files.entries();
        String family = dictionary.byExtension(Dictionary.extension(item.name()))
            .map(Dictionary.Definition::id).orElse("unknown");

        displayGuide(text("format.wait"), "guide.wait");
        detailJob = analyzer.submit(() -> {
            try {
                Fingerprint before = Fingerprint.attributes(files.policy(), item.path());
                if (before.size() != item.size() || java.time.Instant.parse(before.modified()).toEpochMilli() != item.modified()) throw new Failure("CHANGED");
                FormatCheck format = FormatCheck.inspect(files.policy(), item.path());
                boolean uncertain=format.conflict() || format.status()==FormatCheck.Status.EMPTY;
                FileContext context=FileContext.collect(item,family,neighbors,classified);
                if (Thread.currentThread().isInterrupted()) return;
                if (uncertain) {
                    if (!Fingerprint.attributes(files.policy(), item.path()).equals(before)) throw new Failure("CHANGED");
                    presentContext(generation,context,item,assessment,family,true);
                    String caution = format.display() + "\n" + text("format.warn");
                    if (item.entry().category() != Category.NONE) caution = FileGuide.action(item, assessment) + "\n" + caution;
                    publishGuide(generation, caution, format.conflict() ? "format.flag" : "format.notopic",
                        meta + caution + "\n\n" + text("format.check") + "\n" + text("format.notopic"));
                    return;
                }
                SemanticAnalyzer.Result match = semantic.analyze(Dictionary.query(item.name()));
                if (Thread.currentThread().isInterrupted()) return;
                FileGuide.Topic topic = FileGuide.OTHER;
                var checks = profile.configured() ? PurposeGuide.options(family, profile) : List.<PurposeGuide.Check>of();
                int choice = -1;
                boolean contextual = false;
                QwenGuide.Translation translated = null;
                if (qwen != null) {
                    try {
                        qwen.resetUsage();
                        topic = qwen.predict(item.name(), family);
                        if (Thread.currentThread().isInterrupted()) return;
                        choice = qwen.chooseCheck(item.name(), family, topic, checks);
                        if (Thread.currentThread().isInterrupted()) return;
                        if (topic == FileGuide.OTHER || topic.key().equals("graphics"))
                            contextual = qwen.supportsContext(context);
                        if (!contextual && topic == FileGuide.OTHER) translated = qwen.describe(Dictionary.extension(item.name()));
                    }
                    catch (Exception | LinkageError e) {
                        qwen.close();
                        qwen = null;
                        System.err.println("QWEN_PREDICTION_FAILED");
                    }
                }
                if (Thread.currentThread().isInterrupted()) return;
                if (!Fingerprint.attributes(files.policy(), item.path()).equals(before)) throw new Failure("CHANGED");
                String label = qwen == null ? "guide.missing" : topic == FileGuide.OTHER ? "guide.generic" : "guide.ai";

                String tip = checks.isEmpty() ? "" : checks.get(Math.max(0, choice)).display();
                String tipSource = text(choice >= 0 ? "tip.model" : "tip.rule");
                String explanation = FileGuide.render(item, assessment, family, topic, tip, translated,
                    contextual ? text("context.hint."+context.kind()) : "");
                if (!context.evidence().isBlank()) {
                    int at=explanation.indexOf(text("guide.loss"));
                    explanation=explanation.substring(0,at)+context.evidence()+"\n"+explanation.substring(at);
                }
                if (!context.preference().isEmpty()) explanation+="\n"+context.preference();
                if (!context.versions().isEmpty()) explanation+="\n"+text("risk.similar",context.versions().size());
                if (choice >= 0 && topic == FileGuide.OTHER) label = "tip.model";
                String evidence = meta + format.display() + "\n" + text("format.check") + "\n\n" + formatAssessment(assessment) + "\n\n" + text("guide.evidence") + "\n\n" + text("detail.semantic")
                    + "\n" + match.display() + "\n" + text("detail.semanticNote");
                evidence += "\n\n" + (tip.isEmpty() ? text("tip.none") : tipSource + "\n" + tip) + "\n" + text("tip.privacy");
                if (translated != null) {
                    label = "guide.translated";
                    evidence = text(label) + "\n" + translated.english() + "\n" + translated.korean() + "\n\n" + evidence;
                }
                if (contextual) label="context.ai";
                if (!context.evidence().isBlank()) evidence=context.evidence()+"\n"+text("context.source")+"\n\n"+evidence;
                if (!context.preference().isEmpty()) evidence=context.preference()+"\n"+evidence;
                evidence=text("risk.recover")+"\n\n"+evidence;
                presentContext(generation,context,item,assessment,family,false);
                var measured = new InferenceTiming(qwen == null ? null : qwen.usage(),match);
                evidence = measured.details(plan) + "\n\n" + evidence;
                publishGuide(generation, explanation, label, evidence, measured);
            } catch (Exception e) {
                String warning = text("detail.changed") + "\n" + Messages.error(Failure.code(e));
                publishGuide(generation, warning, "guide.privacy", warning);
            }
        });
    }

    private void presentContext(long token,FileContext context, FileItem item,RiskEngine.Assessment assessment,
                                String family, boolean uncertain) {
        SwingUtilities.invokeLater(()->{
            if (token!=detailGeneration || !isDisplayable()) return;
            String key=context.risk(item,assessment,uncertain);
            var color=switch(key) { case "protected" -> GREEN; case "candidate" -> BLUE; case "caution" -> RED; default -> AMBER; };
            impact.setText(text("risk."+key));
            impact.setIcon(new Glyph(key.equals("protected")?"shield":"dot",14,color));
            impact.setForeground(color);
            impact.setBackground(mix(WHITE,color,.08f));
            impact.setVisible(true);
            var suggestion=context.suggestion(key,family);
            String recommendation=text(suggestion==Category.UNKNOWN ? "zone.action.UNKNOWN" : "category."+suggestion);
            advice.setText(uncertain ? text("risk.block") : text("risk.suggest",recommendation));
            advice.setToolTipText(text("risk.recover"));
            advice.setVisible(true);
            if (!context.versions().isEmpty()) {
                var group=new ArrayList<>(context.versions());
                group.add(item);
                group.sort(Comparator.comparingLong(FileItem::modified).reversed());
                related=List.copyOf(group);
                similar.setText(text("versions.open",context.versions().size()));
                similar.setVisible(true);
                similar.getParent().getParent().revalidate();
            }
        });
    }
    private void publishGuide(long generation, String explanation, String label, String evidence) {
        publishGuide(generation,explanation,label,evidence,null);
    }

    private void publishGuide(long generation, String explanation, String label, String evidence, InferenceTiming measured) {
        SwingUtilities.invokeLater(() -> {
            if (generation != detailGeneration || !isDisplayable()) return;
            displayGuide(explanation, label);
            if (measured != null) {
                timing.setText(measured.display());
                if (plan.prefetch() && qwen != null) idle.restart();
            }
            details.setText(evidence);
            details.setCaretPosition(0);
            updateModelStatus();
        });
    }
    private String formatAssessment(RiskEngine.Assessment a) {
        return text("detail.guidance") + ": " + text("guidance." + a.guidance()) + "\n" + text("detail.type") + ": " + a.type() + "\n\n" + text("detail.use") + "\n" + a.use() + "\n\n" + text("detail.folder") + "\n" + a.folder() + "\n\n" + text("detail.impact") + "\n" + a.impact() + "\n\n" + text("detail.evidence") + "\n" + a.evidence();
    }
    private void classify(List<String> paths, Category category, boolean confirmed) {
        if (paths.isEmpty()) { JOptionPane.showMessageDialog(this, text("dialog.noSelection")); return; }
        work(() -> files.classify(paths, category, confirmed), results -> {
            long successes=results.stream().filter(Outcome::success).count();
            if (successes!=results.size()) showResults(results);
            if (successes>0) showToast(text("zone.success",successes,text("category."+category)),true);
            refresh(true);
        });
    }
    private ReviewDrawer drawer() {
        return new ReviewDrawer(this,files,model.items(),this::revealDuplicate,(paths,category)->{
            boolean release=paths.stream().anyMatch(path->files.entry(path).category()==Category.NEEDED);
            if (release && (category!=Category.NONE || JOptionPane.showConfirmDialog(this,text("dialog.unprotect"),
                    text("nav.unprotect"),JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)) return;
            classify(paths,category,release);
        },this::showQueue);
    }
    private void openDrawer(Category category) {
        if (busy || !table.isEnabled()) return;
        hideToast();
        drawer().showPanel(category);
    }
    private void compareSelected() {
        if (!busy && !related.isEmpty()) drawer().compare(related);
    }
    private void undoLast() {
        if (busy || !files.canUndo() || ((FileDragTable)table).dragging()) return;
        if (files.undoNeedsConfirmation() && JOptionPane.showConfirmDialog(this,text("undo.ask"),text("undo.title"),
                JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION) return;
        hideToast();
        work(files::undo,n->{ showToast(text("undo.done",n),false); refresh(true); });
    }
    private void hideToast() {
        toastTimer.stop();
        if (toast!=null) {
            getLayeredPane().remove(toast);
            getLayeredPane().repaint(toast.getBounds());
            toast=null;
        }
    }
    private void showToast(String message,boolean reversible) {
        hideToast();
        toast=new JPanel(new BorderLayout(14,0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g=smooth(graphics);
                g.setColor(INK);
                g.fillRoundRect(0,0,getWidth(),getHeight(),16,16);
                g.dispose();
            }
        };
        toast.setOpaque(false);
        toast.setBorder(BorderFactory.createEmptyBorder(6,16,6,7));
        toast.add(label(message,13,true,WHITE));
        if (reversible) toast.add(Style.button("undo.title","reset",Tone.SOFT,this::undoLast),BorderLayout.EAST);
        var size=toast.getPreferredSize();
        int height=Math.max(42,size.height);
        var layers=getLayeredPane();
        toast.setBounds((layers.getWidth()-size.width)/2,layers.getHeight()-height-12,size.width,height);
        layers.add(toast,JLayeredPane.POPUP_LAYER);
        layers.revalidate();
        toastTimer.restart();
    }
    private void unprotect() {
        List<String> selected = model.selectedPaths(table); if (selected.isEmpty()) return;
        if (JOptionPane.showConfirmDialog(this, text("dialog.unprotect"), text("nav.unprotect"), JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) classify(selected, Category.NONE, true);
    }
    private void settings() {
        if (busy) return;
        var device = InferencePlan.Hardware.detect();
        Settings settings = SettingsDialog.show(this,files.settings(),device);
        if (settings != null) applySettings(settings,device);
    }

    private void applySettings(Settings settings, InferencePlan.Hardware device) {
        work(() -> { files.saveSettings(settings); return settings; }, result -> {
            configureModels(device.resolve(result.performance()));
            setup.setVisible(false);
            if (!settings.preference().equals("large")) sorter.setSortKeys(List.of());
            refresh(true);
        });
    }
    private void showQueue() {
        if (busy) return;
        List<String> queued = files.queued(); if (queued.isEmpty()) { JOptionPane.showMessageDialog(this, text("queue.empty")); return; }
        JDialog dialog = new JDialog(this, text("queue.title"), true); dialog.setSize(780, 480); dialog.setLocationRelativeTo(this);
        JList<String> list = new JList<>(queued.toArray(String[]::new)); list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION); list.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12)); list.setFixedCellHeight(36); dialog.add(scroll(list), BorderLayout.CENTER);
        JPanel buttons = row(FlowLayout.RIGHT,8); buttons.setBorder(BorderFactory.createEmptyBorder(12,16,12,16)); JButton cancel = button("queue.cancel", () -> { List<String> paths = list.getSelectedValuesList(); dialog.dispose(); work(() -> files.cancelQueue(paths), r -> { showResults(r); refresh(true); }); });
        buttons.add(cancel); buttons.add(button("queue.preflight", () -> { dialog.dispose(); preflight(); })); buttons.add(button("dialog.close", dialog::dispose)); dialog.add(buttons, BorderLayout.SOUTH); dialog.setVisible(true);
    }
    private void preflight() {
        work(deletion::preflight, approval -> {
            StringBuilder preview = new StringBuilder(text("queue.finalIntro", approval.accepted().size(), Messages.bytes(approval.bytes())));
            for (var row : approval.accepted().entrySet()) {
                String name = Path.of(row.getKey()).getFileName().toString(); FileItem item = new FileItem(row.getKey(), name, false, row.getValue().size(), 0, files.entry(row.getKey()));
                RiskEngine.Assessment a = risk.assess(item, files.settings());
                FormatCheck format = approval.format(row.getKey());
                if (format.conflict() || format.status() == FormatCheck.Status.EMPTY) {
                    preview.append(row.getKey()).append("  |  ").append(Messages.bytes(row.getValue().size()))
                        .append('\n').append(format.display()).append('\n').append(text("format.warn")).append('\n');
                    continue;
                }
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
        if (busy) return; hideToast(); busy = true; table.setEnabled(false); status.setText(text("busy"));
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
            super.getTableCellRendererComponent(t,value,selected,focus,row,column);
            FileItem item = model.item(t.convertRowIndexToModel(row));
            Category category = item.entry().category();
            setIcon(null);
            setIconTextGap(9);
            setFont(font(column == 0 ? 14 : 13,false));
            setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0,column==0 && selected ? 3 : 0,1,0,
                    selected ? new Color(0xC2D6FF) : new Color(0xEEF1F6)),
                BorderFactory.createEmptyBorder(0,column==0 && selected ? 7 : 10,0,6)));
            setBackground(selected ? new Color(0xE6EFFF) : row == hoverRow ? new Color(0xF1F6FF) : WHITE);
            setForeground(column==0 ? INK : MUTED);
            if (column==0) {
                setIcon(new Glyph(item.directory() ? "folder" : "file",20,BLUE));
                setToolTipText(item.name());
                if (selected) setForeground(BLUE);
            } else setToolTipText(null);
            if (value instanceof Long size) setText(item.directory() ? "-" : Messages.bytes(size));
            if (value instanceof Date date) {
                setText(date.getTime()==0 ? "-" : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(date));
                setToolTipText(getText());
            }
            if (column==4) {
                if (item.directory()) setText("-");
                else {
                    Color state = switch (category) {
                        case DELETE -> RED;
                        case UNKNOWN -> AMBER;
                        case NEEDED -> GREEN;
                        default -> MUTED;
                    };
                    boolean error = item.entry().operation() == Operation.FAILED;
                    setText(error ? text("operation.FAILED") : text("category."+category));
                    setIcon(new Glyph("dot",11,error ? RED : state));
                    setForeground(error ? RED : state);
                    setToolTipText(value.toString());
                }
            }
            return this;
        }
    }
}
