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
    private final JLabel count = new JLabel();
    private boolean hovering;
    private final Color accent;
    public DropZonePanel(Category category, Color accent, Object owner, Consumer<List<String>> onDrop, Runnable onClick) {
        this.accent = accent; setLayout(new BorderLayout(0, 12)); setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        JLabel title = new JLabel(text("category." + category)); title.setFont(title.getFont().deriveFont(Font.BOLD, 20f)); title.setForeground(accent);
        add(title, BorderLayout.NORTH);
        JLabel hint = new JLabel("<html>" + text("zone." + category) + "</html>"); hint.setForeground(new Color(94, 108, 124)); add(hint, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout()); footer.setOpaque(false); footer.add(count, BorderLayout.NORTH);
        JButton action = new JButton(text("zone.selected")); action.addActionListener(e -> onClick.run()); footer.add(action, BorderLayout.SOUTH); add(footer, BorderLayout.SOUTH);
        updateCount(0, 0);
        new DropTarget(this, DnDConstants.ACTION_COPY, new DropTargetAdapter() {
            private boolean valid(DropTargetDragEvent e) {
                try { return e.isDataFlavorSupported(FLAVOR) && ((Payload)e.getTransferable().getTransferData(FLAVOR)).owner() == owner; }
                catch (Exception ex) { return false; }
            }
            @Override public void dragEnter(DropTargetDragEvent e) { dragOver(e); }
            @Override public void dragOver(DropTargetDragEvent e) { hovering = valid(e); if (hovering) e.acceptDrag(DnDConstants.ACTION_COPY); else e.rejectDrag(); repaint(); }
            @Override public void dragExit(DropTargetEvent e) { hovering = false; repaint(); }
            @Override public void drop(DropTargetDropEvent e) {
                hovering = false; repaint();
                try {
                    if (!e.isDataFlavorSupported(FLAVOR)) { e.rejectDrop(); return; }
                    Payload payload = (Payload)e.getTransferable().getTransferData(FLAVOR);
                    if (payload.owner() != owner) { e.rejectDrop(); return; }
                    e.acceptDrop(DnDConstants.ACTION_COPY); onDrop.accept(payload.paths()); e.dropComplete(true);
                } catch (Exception ex) { e.dropComplete(false); }
            }
        }, true);
    }
    public void updateCount(long n, long bytes) { count.setText(text("zone.count", n, Messages.bytes(bytes))); }
    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D)graphics.create(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(hovering ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 30) : Color.WHITE); g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 18, 18);
        g.setColor(hovering ? accent : new Color(219, 226, 234));
        if (hovering) g.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{6, 5}, 0));
        g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 18, 18); g.dispose(); super.paintComponent(graphics);
    }
}
