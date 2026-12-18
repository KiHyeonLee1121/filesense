package filesense;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Path2D;

record Glyph(String name, int size, Color ink) implements Icon {
    @Override public int getIconWidth() { return size; }
    @Override public int getIconHeight() { return size; }

    private static Path2D line(double... xy) {
        var p = new Path2D.Double();
        p.moveTo(xy[0],xy[1]);
        for (int i=2;i<xy.length;i+=2) p.lineTo(xy[i],xy[i+1]);
        return p;
    }
    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = Style.smooth(graphics);
        g.translate(x,y);
        g.scale(size/24d,size/24d);
        Color color = ink == null ? c.getForeground() : ink;
        g.setColor(c.isEnabled() ? color : new Color(0x99A6B8));
        g.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch (name) {
            case "chart" -> { g.drawRoundRect(3,3,18,18,4,4); g.drawLine(8,16,8,12); g.drawLine(12,16,12,7); g.drawLine(16,16,16,10); }
            case "back" -> g.draw(line(14,5,7,12,14,19));
            case "up" -> { g.draw(line(5,11,12,4,19,11)); g.drawLine(12,4,12,20); }
            case "arrow" -> { g.drawLine(4,12,20,12); g.draw(line(14,6,20,12,14,18)); }
            case "refresh" -> { g.drawArc(4,4,16,16,48,283);g.draw(line(19,3,19,8,14,8)); }
            case "search" -> { g.drawOval(3,3,14,14);g.drawLine(15,15,21,21); }
            case "copy" -> { g.drawRoundRect(8,8,13,13,3,3);g.draw(line(5,16,3,16,3,3,16,3,16,5)); }
            case "history" -> { g.drawArc(4,4,16,16,160,300);g.draw(line(2,5,3,10,8,9));g.draw(line(12,7,12,12,16,14)); }
            case "settings" -> {
                for (int i=0;i<3;i++) {
                    int h=5+i*7, mid=i==1 ? 15 : 9;
                    g.drawLine(3,h,mid-3,h);g.drawLine(mid+3,h,21,h);g.drawOval(mid-2,h-2,4,4);
                }
            }
            case "reset" -> { g.draw(line(9,4,4,9,9,14));g.drawLine(4,9,15,9);g.drawArc(10,9,10,10,90,-180);g.drawLine(15,19,8,19); }
            case "lock" -> { g.drawRoundRect(5,10,14,11,3,3);g.drawArc(8,2,8,12,0,180);g.drawLine(16,8,16,10);g.drawLine(12,14,12,17); }
            case "trash" -> {
                g.draw(line(5,7,6,21,18,21,19,7));g.drawLine(3,6,21,6);g.draw(line(9,6,9,3,15,3,15,6));
                g.drawLine(10,10,10,17);g.drawLine(14,10,14,17);
            }
            case "shield" -> {
                Path2D p=line(12,2,21,6,20,14);
                p.quadTo(19,19,12,22);p.quadTo(5,19,4,14);p.lineTo(3,6);p.closePath();
                g.draw(p);g.draw(line(8,12,11,15,16,9));
            }
            case "help" -> {
                g.drawOval(2,2,20,20);
                var p=line(9,9,9,9);p.curveTo(9,4,17,5,15,10);p.curveTo(14,12,12,11,12,14);
                g.draw(p);g.fillOval(11,16,2,2);
            }
            case "spark" -> {
                g.fill(line(10,3,13,10,20,13,13,16,10,23,7,16,0,13,7,10));
                g.fill(line(19,0,20.5,4,24,5,20.5,6.5,19,10,17.5,6.5,14,5,17.5,4));
            }
            case "folder" -> {
                g.setColor(new Color(0xDE972B));
                g.fillRoundRect(1,4,10,8,3,3);g.fillRoundRect(1,6,22,14,4,4);
                g.setColor(new Color(0xFFCB60));g.fillRoundRect(1,8,22,13,4,4);
            }
            case "path" -> g.draw(line(2,5,10,5,12,8,22,8,22,20,2,20,2,5));
            case "file" -> {
                g.draw(line(5,2,14,2,20,8,20,22,5,22,5,2));g.draw(line(14,2,14,8,20,8));
                g.drawLine(9,12,16,12);g.drawLine(9,16,14,16);
            }
            case "dot" -> g.fillOval(5,5,14,14);
            case "down" -> g.draw(line(6,9,12,15,18,9));
            default -> g.drawOval(4,4,16,16);
        }
        g.dispose();
    }
}
