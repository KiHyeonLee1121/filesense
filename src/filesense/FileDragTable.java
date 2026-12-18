package filesense;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.*;
import static filesense.Style.*;

// Local gestures keep the pointer inside Swing. No file paths are exported to the OS.
final class FileDragTable extends JTable {
    private static final long serialVersionUID = 1L;
    private final FileTableModel files;
    private final Supplier<Collection<DropZonePanel>> targets;
    private final Ghost ghost = new Ghost();
    private MouseEvent press;
    private boolean deferred;
    private List<String> paths = List.of();
    private DropZonePanel target;

    FileDragTable(FileTableModel files, JFrame window, Supplier<Collection<DropZonePanel>> targets) {
        super(files);
        this.files = files;
        this.targets = targets;
        window.setGlassPane(ghost);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowDeactivated(WindowEvent event) { cancelDrag(); }
        });
        getInputMap().put(KeyStroke.getKeyStroke("ESCAPE"),"cancelDrag");
        getActionMap().put("cancelDrag",new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { cancelDrag(); }
        });
    }

    @Override protected void processMouseEvent(MouseEvent e) {
        if (e.getID()==MouseEvent.MOUSE_PRESSED && isEnabled() && SwingUtilities.isLeftMouseButton(e)) {
            cancelDrag();
            int row = rowAtPoint(e.getPoint());
            if (row >= 0 && !e.isShiftDown() && !e.isControlDown() && !e.isMetaDown()) {
                var item = files.item(convertRowIndexToModel(row));
                if (!item.directory() && item.entry().error().isEmpty()) {
                    press = e;
                    deferred = isRowSelected(row) && getSelectedRowCount()>1;
                    if (deferred) { requestFocusInWindow(); return; }
                }
            }
        } else if (e.getID()==MouseEvent.MOUSE_RELEASED && press != null && SwingUtilities.isLeftMouseButton(e)) {
            if (paths.isEmpty() && deferred) super.processMouseEvent(press);
            if (!deferred || paths.isEmpty()) super.processMouseEvent(e);
            var drop = paths.isEmpty() ? null : hit(e.getPoint());
            var payload = paths;
            if (drop != null && isEnabled()) animateDrop(drop);
            cancelDrag();
            if (drop != null && isEnabled()) drop.receive(payload);
            return;
        }
        super.processMouseEvent(e);
    }

    @Override protected void processMouseMotionEvent(MouseEvent e) {
        if (press == null || e.getID()!=MouseEvent.MOUSE_DRAGGED) { super.processMouseMotionEvent(e); return; }
        if (paths.isEmpty()) {
            if (press.getPoint().distance(e.getPoint()) < 5) return;
            for (int row : getSelectedRows()) {
                var item = files.item(convertRowIndexToModel(row));
                if (item.directory() || !item.entry().error().isEmpty()) return;
            }
            var selected = files.selectedPaths(this);
            if (selected.isEmpty()) return;
            paths = List.copyOf(selected);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            ghost.setVisible(true);
        }
        for (var zone : targets.get()) {
            Point p = SwingUtilities.convertPoint(this,e.getPoint(),zone);
            double dx = Math.max(0,Math.max(-p.x,p.x-zone.getWidth()));
            double dy = Math.max(0,Math.max(-p.y,p.y-zone.getHeight()));
            zone.proximity((float)Math.max(0,1-Math.hypot(dx,dy*3)/92));
        }
        var next = hit(e.getPoint());
        if (next != target) {
            if (target != null) target.preview(0);
            target = next;
            if (target != null) target.preview(paths.size());
        }
        ghost.moveTo(SwingUtilities.convertPoint(this,e.getPoint(),ghost));
    }

    private DropZonePanel hit(Point point) {
        for (var zone : targets.get()) {
            if (zone.isVisible() && zone.contains(SwingUtilities.convertPoint(this,point,zone))) return zone;
        }
        return null;
    }

    boolean dragging() { return !paths.isEmpty(); }
    void cancelDrag() {
        if (target != null) target.preview(0);
        target = null;
        press = null;
        deferred = false;
        if (!paths.isEmpty()) {
            for (var zone : targets.get()) zone.proximity(0);
            ghost.setVisible(false);
            setCursor(Cursor.getDefaultCursor());
            paths = List.of();
        }
    }

    private void animateDrop(DropZonePanel zone) {
        var layers = getRootPane().getLayeredPane();
        Point from=SwingUtilities.convertPoint(ghost,ghost.anchor.x+29,ghost.anchor.y+27,layers);
        Point to=SwingUtilities.convertPoint(zone,zone.getWidth()/2,zone.getHeight()/2,layers);
        long start=System.nanoTime();
        var tile = new JComponent() {
            @Override protected void paintComponent(Graphics graphics) {
                double fraction=Math.min(1,(System.nanoTime()-start)/225000000d);
                double scale=1-.85*fraction*fraction;
                Graphics2D g=smooth(graphics);
                g.translate(28,28);
                g.rotate(-.18*fraction);
                g.scale(scale,scale);
                g.setComposite(AlphaComposite.SrcOver.derive((float)(1-Math.pow(fraction,4))));
                g.setColor(WHITE); g.fillOval(-24,-24,48,48);
                g.setColor(zone.accent()); g.fillOval(-21,-21,42,42);
                new Glyph(zone.icon(),24,WHITE).paintIcon(this,g,-12,-12);
                g.dispose();
            }
        };
        tile.setBounds(from.x-28,from.y-28,56,56);
        layers.add(tile,JLayeredPane.DRAG_LAYER);
        new Timer(15,e->{
            double t=Math.min(1,(System.nanoTime()-start)/225000000d);
            double u=t*(2-t);
            if (t==1 || !layers.isDisplayable()) {
                ((Timer)e.getSource()).stop();
                layers.remove(tile);
                layers.repaint(tile.getBounds());
            } else {
                tile.setLocation((int)(from.x+(to.x-from.x)*u)-28,(int)(from.y+(to.y-from.y)*u-13*Math.sin(t*Math.PI))-28);
                tile.repaint();
            }
        }).start();
    }

    private final class Ghost extends JComponent {
        private static final long serialVersionUID = 1L;
        private Point anchor = new Point();
        private static final int W = 224, H = 62;
        Ghost() { setOpaque(false); setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); }
        void moveTo(Point p) {
            repaint(anchor.x,anchor.y,W,H);
            int width = target==null ? W : 82;
            int y=p.y+10;
            if (target!=null) {
                Point relative=SwingUtilities.convertPoint(this,p,target);
                if (relative.y<target.getHeight()/2) y=p.y-H-2;
            }
            anchor = new Point(p.x+width+12 > getWidth() ? p.x-width-9 : p.x+12,
                Math.max(0,Math.min(y,getHeight()-H)));
            repaint(anchor.x,anchor.y,W,H);
        }
        @Override protected void paintComponent(Graphics graphics) {
            if (paths.isEmpty()) return;
            Graphics2D g = smooth(graphics);
            g.translate(anchor.x+6,anchor.y+4);
            Color color = target == null ? BLUE : target.accent();
            if (target != null) {
                g.setColor(new Color(10,28,60,32));
                g.fillOval(-2,1,50,50);
                g.setColor(WHITE);
                g.fillOval(0,0,46,46);
                g.setColor(color);
                g.fillOval(3,3,40,40);
                new Glyph(target.icon(),25,WHITE).paintIcon(this,g,11,10);
                String count = String.valueOf(paths.size());
                g.setFont(font(12,true));
                int badge = Math.max(20,g.getFontMetrics().stringWidth(count)+8);
                g.setColor(WHITE);
                g.fillRoundRect(31,24,badge+4,24,24,24);
                g.setColor(INK);
                g.fillRoundRect(33,26,badge,20,20,20);
                g.setColor(WHITE);
                g.drawString(count,33+(badge-g.getFontMetrics().stringWidth(count))/2,41);
                g.dispose();
                return;
            }
            for (int i=5;i>=1;i--) {
                g.setColor(new Color(12,31,70,8));
                g.fillRoundRect(-i,3-i,210+i*2,46+i*2,16+i,16+i);
            }
            for (int i=Math.min(2,paths.size()-1); i>0;i--) {
                g.setColor(mix(WHITE,BLUE,.09f*i));
                g.fillRoundRect(5*i,5*i,210-10*i,46,15,15);
                g.setColor(mix(WHITE,BLUE,.32f));
                g.drawRoundRect(5*i,5*i,210-10*i,46,15,15);
            }
            g.setColor(WHITE);
            g.fillRoundRect(0,0,210,46,15,15);
            g.setColor(mix(WHITE,color,.48f));
            g.drawRoundRect(0,0,210,46,15,15);
            g.setColor(mix(WHITE,color,.28f));
            g.fillRoundRect(6,5,31,31,10,10);
            g.setColor(color);
            g.fillRoundRect(9,8,31,31,10,10);
            new Glyph("file",21,WHITE).paintIcon(this,g,14,13);
            g.setColor(INK);
            g.setFont(font(13,true));
            String label = Path.of(paths.get(0)).getFileName().toString();
            String count = String.valueOf(paths.size());
            int badge = Math.max(24,g.getFontMetrics().stringWidth(count)+12);
            int width = 150-badge;
            while (label.length()>6 && g.getFontMetrics().stringWidth(label)>width)
                label = label.substring(0,label.length()-6)+"\u2026"+label.substring(label.length()-4);
            g.drawString(label,49,28);
            g.setColor(mix(WHITE,color,.12f));
            g.fillRoundRect(202-badge,11,badge,24,24,24);
            g.setColor(color);
            g.drawString(count,202-(badge+g.getFontMetrics().stringWidth(count))/2,28);
            g.dispose();
        }
    }
}
