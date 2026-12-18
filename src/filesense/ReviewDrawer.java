package filesense;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.function.*;
import javax.swing.*;
import static filesense.Style.*;
import static filesense.Domain.*;
import static filesense.Messages.text;

final class ReviewDrawer extends JDialog {
    private final JPanel body = new JPanel(new BorderLayout(0,18));
    private final JLabel title = label("",21,true,INK);
    private final FileService files;
    private final List<FileItem> items;
    private final Consumer<String> reveal;
    private final BiConsumer<List<String>,Category> classify;
    private final Runnable queue;
    private final JPanel page = clear(new BorderLayout(0,16));
    private final JFrame owner;
    private record Row(String path, long bytes, String date, Category category) {}
    private static final List<Category> CATEGORIES=List.of(Category.DELETE,Category.UNKNOWN,Category.NEEDED);

    ReviewDrawer(JFrame owner,FileService files,List<FileItem> items,Consumer<String> reveal,
                 BiConsumer<List<String>,Category> classify,Runnable queue) {
        super(owner,true);
        this.owner=owner;
        this.files=files;
        this.items=items;
        this.reveal=reveal;
        this.classify=classify;
        this.queue=queue;
        setUndecorated(true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        body.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,1,0,0,LINE),
            BorderFactory.createEmptyBorder(24,24,24,24)));
        JPanel heading=clear(new BorderLayout());
        heading.add(title);
        heading.add(button("dialog.close","",Tone.QUIET,this::dispose),BorderLayout.EAST);
        body.add(heading,BorderLayout.NORTH);
        body.add(page);
        setContentPane(body);
        getRootPane().registerKeyboardAction(e->dispose(),KeyStroke.getKeyStroke("ESCAPE"),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
    void showPanel(Category category) {
        if (category==null) dashboard(); else category(category);
        present();
    }
    void compare(List<FileItem> versions) {
        versions(versions);
        present();
    }
    private void present() {
        var pane=owner.getContentPane();
        Point p=pane.getLocationOnScreen();
        int right=p.x+pane.getWidth(), w=Math.min(565,pane.getWidth()), h=pane.getHeight();
        var shade=new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(new Color(20,38,70,46)); g.fillRect(0,0,getWidth(),getHeight());
            }
        };
        shade.setOpaque(false);
        var layers=owner.getLayeredPane();
        shade.setBounds(0,0,layers.getWidth(),layers.getHeight());
        layers.add(shade,JLayeredPane.MODAL_LAYER);
        setBounds(right-10,p.y,10,h);
        long start=System.nanoTime();
        var slide=new javax.swing.Timer(15,e->{
            double t=Math.min(1,(System.nanoTime()-start)/205000000d);
            int width=(int)(10+(w-10)*(1-Math.pow(1-t,3)));
            setBounds(right-width,p.y,width,h);
            if (t>=1) ((javax.swing.Timer)e.getSource()).stop();
        });
        slide.start();
        try { setVisible(true); }
        finally { slide.stop(); layers.remove(shade); layers.repaint(); }
    }

    private static Color accent(Category c) {
        return switch(c) { case DELETE -> RED; case NEEDED -> GREEN; case UNKNOWN -> AMBER; default -> MUTED; };
    }
    private static String icon(Category c) {
        return switch(c) { case DELETE -> "trash"; case NEEDED -> "shield"; case UNKNOWN -> "help"; default -> "reset"; };
    }
    private static String date(long ms) { return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(ms)); }
    private List<Row> rows(Category category) {
        List<Row> result=new ArrayList<>();
        files.entries().forEach((path,e)->{
            if (e.category()==category && e.operation()!=Operation.COMPLETED) {
                var f=e.fingerprint();
                result.add(new Row(path,f==null?0:f.size(),f==null?"":date(java.time.Instant.parse(f.modified()).toEpochMilli()),category));
            }
        });
        result.sort(Comparator.comparing(Row::date).reversed().thenComparing(Row::path));
        return result;
    }
    private void dashboard() {
        title.setText(text("dashboard.title"));
        page.removeAll();
        JPanel stack=clear(new GridLayout(0,1,0,9));
        List<FileItem> all=items.stream().filter(x->!x.directory() && x.entry().error().isEmpty()).toList();
        long total=all.size();
        long done=all.stream().filter(x->x.entry().category()!=Category.NONE && x.entry().operation()!=Operation.COMPLETED).count();
        long unassigned=total-done;
        stack.add(label(text("dashboard.folder",total,Messages.bytes(all.stream().mapToLong(FileItem::size).sum())),15,true,INK));
        JProgressBar bar=new JProgressBar(0,Math.max(1,(int)total));
        bar.setValue((int)done);
        bar.setForeground(BLUE);
        bar.setPreferredSize(new Dimension(400,9));
        JPanel progress=clear(new BorderLayout(0,7));
        progress.add(label(text("dashboard.progress",done,unassigned,total==0?0:100*done/total),14,false,MUTED));
        progress.add(bar,BorderLayout.SOUTH);
        stack.add(progress);
        List<FileItem> similar=FileContext.variants(all);
        var compare=new Style.Button(text("dashboard.similar",similar.size()),"copy",Tone.OUTLINE,BLUE,()->versions(similar));
        compare.setEnabled(!similar.isEmpty());
        stack.add(compare);
        stack.add(label(text("dashboard.all"),15,true,INK));
        long count=0,bytes=0;
        for (Category c:CATEGORIES) {
            var batch=rows(c);
            long sum=batch.stream().mapToLong(Row::bytes).sum();
            count+=batch.size(); bytes+=sum;
            var b=new Style.Button(text("dashboard.category",text("category."+c),batch.size(),Messages.bytes(sum)),
                icon(c),Tone.SOFT,accent(c),()->category(c));
            b.setHorizontalAlignment(SwingConstants.LEFT);
            stack.add(b);
        }
        stack.add(label(text("dashboard.total",count,Messages.bytes(bytes)),14,true,INK));
        stack.add(label(text("dashboard.notice"),12,false,MUTED));
        stack.setPreferredSize(new Dimension(420,460));
        JPanel block=clear(new BorderLayout());
        block.add(stack,BorderLayout.NORTH);
        page.add(scroll(block));
        page.revalidate(); page.repaint();
    }
    private void category(Category cat) { showRows(cat,rows(cat)); }
    private void versions(List<FileItem> group) {
        showRows(null,group.stream().map(i->new Row(i.path(),i.size(),date(i.modified()),i.entry().category())).toList());
    }
    private void showRows(Category cat,List<Row> rows) {
        page.removeAll();
        boolean versions=cat==null;
        title.setText(versions?text("versions.title"):text("category."+cat));
        JPanel intro=clear(new BorderLayout(8,7));
        intro.add(button("dashboard.title","back",Tone.QUIET,this::dashboard),BorderLayout.WEST);
        intro.add(label(text("drawer.count",rows.size(),Messages.bytes(rows.stream().mapToLong(Row::bytes).sum())),14,true,INK));
        intro.add(label(text(versions?"versions.hint":"drawer.hint"),12,false,MUTED),BorderLayout.SOUTH);
        page.add(intro,BorderLayout.NORTH);
        var list=new JList<Row>(rows.toArray(Row[]::new));
        list.setSelectionMode(versions?ListSelectionModel.SINGLE_SELECTION:ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        list.setFixedCellHeight(78);
        list.setFixedCellWidth(460);
        list.setCellRenderer((l,r,i,chosen,focus)->{
            JPanel panel=new JPanel(new GridLayout(3,1,0,1));
            panel.setBorder(BorderFactory.createEmptyBorder(6,12,6,12));
            panel.setBackground(chosen?new Color(0xE7EFFF):i%2==0?BG:WHITE);
            var file=Path.of(r.path());
            JLabel name=label(file.getFileName().toString(),14,true,chosen?BLUE:INK);
            name.setIcon(new Glyph("file",16,chosen?BLUE:MUTED));
            panel.add(name);
            panel.add(label(text("drawer.meta",r.date(),Messages.bytes(r.bytes()),text("category."+r.category())),12,false,accent(r.category())));
            String parent=file.getParent()==null?text("ui.root"):file.getParent().toString();
            if (parent.codePointCount(0,parent.length())>54) parent="\u2026"+parent.substring(parent.offsetByCodePoints(parent.length(),-52));
            panel.add(label(parent,12,false,MUTED));
            panel.setToolTipText(r.path());
            return panel;
        });
        ToolTipManager.sharedInstance().registerComponent(list);
        if (rows.isEmpty()) page.add(label(text("drawer.empty"),15,false,MUTED)); else page.add(scroll(list));
        JPanel actions=clear(new GridLayout(0,1,0,9));
        Runnable open=()->{
            if (list.getSelectedIndices().length!=1) return;
            String path=list.getSelectedValue().path();
            dispose(); reveal.accept(path);
        };
        var locate=button("dup.open","path",Tone.PRIMARY,open);
        locate.setEnabled(false);
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount()==2) open.run(); }
        });
        actions.add(locate);
        var controls=clear(new GridLayout(1,0,6,0));
        if (!versions) {
            for (Category c:Category.values()) {
                if (c==cat || cat==Category.NEEDED && c!=Category.NONE) continue;
                String name=c==Category.NONE ? text(cat==Category.NEEDED?"nav.unprotect":"nav.reset"):text("category."+c);
                var b=new Style.Button(name,icon(c),Tone.SOFT,accent(c),()->{
                    List<String> keys=list.getSelectedValuesList().stream().map(Row::path).toList();
                    if (!keys.isEmpty()) { dispose(); classify.accept(keys,c); }
                });
                b.setEnabled(false);
                controls.add(b);
            }
            actions.add(controls);
            if (cat==Category.DELETE && !rows.isEmpty()) actions.add(button("drawer.review","trash",Tone.OUTLINE,()->{dispose();queue.run();}));
        }
        list.addListSelectionListener(e->{
            locate.setEnabled(list.getSelectedIndices().length==1);
            for (Component button:controls.getComponents()) button.setEnabled(!list.isSelectionEmpty());
        });
        page.add(actions,BorderLayout.SOUTH);
        page.revalidate(); page.repaint();
    }
}
