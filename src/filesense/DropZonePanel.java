package filesense;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.dnd.*;
import java.util.List;
import java.util.function.Consumer;
import static filesense.Domain.*;
import static filesense.Messages.text;

public final class DropZonePanel extends JPanel {
    private static final long serialVersionUID = 1L;
    public record Payload(Object owner, List<String> paths) { public Payload { paths = List.copyOf(paths); } }
    public static final DataFlavor FLAVOR = localFlavor();
    private static DataFlavor localFlavor() {
        try { return new DataFlavor(DataFlavor.javaJVMLocalObjectMimeType + ";class=" + Payload.class.getName(), "FileSense internal selection", Payload.class.getClassLoader()); }
        catch (ClassNotFoundException e) { throw new ExceptionInInitializerError(e); }
    }
    private final JButton count;
    private final Style.Motion near = new Style.Motion(this);
    private boolean hovering;
    private final JLabel hint;
    private final Category category;
    private final Consumer<List<String>> onDrop;
    private final String icon;
    private long dropped;
    private float compression;
    private final Timer spring = new Timer(15, e -> {
        double t = Math.min(1,(System.nanoTime()-dropped)/360_000_000.0);
        compression = (float)(t < .26 ? Math.sin(t/.26*Math.PI/2)
            : Math.cos((t-.26)*Math.PI*2.25)*Math.pow((1-t)/.74,2));
        if (t >= 1) ((Timer)e.getSource()).stop();
        repaint();
    });
    private final Style.Motion motion = new Style.Motion(this);
    private final Color accent;
    public DropZonePanel(Category category, Color accent, Object owner, Consumer<List<String>> onDrop, Runnable onClick) {
        this(category,accent,owner,onDrop,onClick,()->{});
    }
    DropZonePanel(Category category,Color accent,Object owner,Consumer<List<String>> onDrop,Runnable onClick,Runnable open) {
        this.accent = accent;
        this.category = category;
        this.onDrop = onDrop;
        setLayout(new BorderLayout(0,6));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(17,18,17,18));
        icon = switch (category) {
            case DELETE -> "trash";
            case NEEDED -> "shield";
            default -> "help";
        };
        JLabel title = Style.label(text("category."+category),17,true,Style.INK);
        title.setIcon(new Glyph(icon,21,accent));
        title.setIconTextGap(9);
        count = new Style.Button("","arrow",Style.Tone.QUIET,accent,open);
        count.setHorizontalTextPosition(SwingConstants.LEFT);
        count.setFont(Style.font(12,true));
        count.getAccessibleContext().setAccessibleName(text("drawer.open",text("category."+category)));
        count.setForeground(Style.MUTED);
        JPanel heading = Style.clear(new BorderLayout());
        heading.add(title, BorderLayout.CENTER);
        heading.add(count, BorderLayout.EAST);
        add(heading,BorderLayout.NORTH);
        hint = Style.label("<html>"+text("zone."+category)+"</html>",13,false,Style.MUTED);
        add(hint,BorderLayout.CENTER);
        var action = new Style.Button(text("zone.action."+category),"arrow",Style.Tone.SOFT,accent,onClick);
        action.setHorizontalTextPosition(SwingConstants.LEFT);
        action.getAccessibleContext().setAccessibleDescription(text("category."+category));
        add(action,BorderLayout.SOUTH);
        var viewer = new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount()==1) open.run();
            }
        };
        for (JComponent c : List.of(this,heading,title,hint)) {
            c.addMouseListener(viewer);
            c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            c.setToolTipText(text("drawer.open",text("category."+category)));
        }
        updateCount(0,0);
        new DropTarget(this, DnDConstants.ACTION_COPY, new DropTargetAdapter() {
            private int acceptedCount(DropTargetDragEvent e) {
                try {
                    if (!e.isDataFlavorSupported(FLAVOR)) return 0;
                    Payload data = (Payload)e.getTransferable().getTransferData(FLAVOR);
                    return data.owner() == owner ? data.paths().size() : 0;
                } catch (Exception ex) { return 0; }
            }
            @Override public void dragEnter(DropTargetDragEvent e) { dragOver(e); }
            @Override public void dragOver(DropTargetDragEvent e) {
                preview(acceptedCount(e));
                if (hovering) e.acceptDrag(DnDConstants.ACTION_COPY); else e.rejectDrag();
            }
            @Override public void dragExit(DropTargetEvent e) { preview(0); }
            @Override public void drop(DropTargetDropEvent e) {
                preview(0);
                try {
                    if (!e.isDataFlavorSupported(FLAVOR)) { e.rejectDrop(); return; }
                    Payload payload = (Payload)e.getTransferable().getTransferData(FLAVOR);
                    if (payload.owner() != owner) { e.rejectDrop(); return; }
                    e.acceptDrop(DnDConstants.ACTION_COPY); receive(payload.paths()); e.dropComplete(true);
                } catch (Exception ex) { e.dropComplete(false); }
            }
        }, true);
    }
    void preview(int n) {
        if (hovering == (n > 0)) return;
        hovering = n > 0;
        motion.to(hovering ? 1 : 0);
        hint.setText("<html>" + (hovering ? text("zone.preview", n, text("category." + category)) : text("zone." + category)) + "</html>");
        hint.setForeground(hovering ? accent : Style.MUTED);
        repaint();
    }

    void proximity(float strength) { near.to(strength); }
    Color accent() { return accent; }
    String icon() { return icon; }
    void receive(List<String> paths) {
        preview(0);
        dropped = System.nanoTime();
        spring.restart();
        onDrop.accept(paths);
    }
    @Override public void paint(Graphics graphics) {
        Graphics2D g = Style.smooth(graphics);
        double scale = 1 - .082 * compression - .014 * motion.value() - .006 * near.value();
        g.translate(getWidth()*(1-scale)/2,getHeight()*(1-scale)/2);
        g.scale(scale,scale);
        super.paint(g);
        g.dispose();
    }
    public void updateCount(long n, long bytes) { count.setText(text("zone.amount",n));
        count.setToolTipText(text("zone.count", n, Messages.bytes(bytes))); }
    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Style.smooth(graphics);
        float amount = Math.max(near.value()*.62f,Math.max(motion.value(), compression));
        if (hovering) g.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,1,new float[]{6,5},0));
        Style.surface(g,getWidth(),getHeight(),Style.mix(Color.WHITE,accent,amount*.12f),
            Style.mix(Style.LINE,accent,amount),18);
        g.dispose();
        super.paintComponent(graphics);
    }
}
