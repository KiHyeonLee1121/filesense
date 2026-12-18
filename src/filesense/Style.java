package filesense;

import com.formdev.flatlaf.FlatLightLaf;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Objects;
import static filesense.Messages.text;

final class Style {
    static final Color BG = new Color(0xF4F6FA), INK = new Color(0x162543), MUTED = new Color(0x586984),
        LINE = new Color(0xDFE5EF), BLUE = new Color(0x154EDD), GREEN = new Color(0x08795F),
        RED = new Color(0xC34248), AMBER = new Color(0x9A610A);
    static final Color WHITE = Color.WHITE;
    private Style() {}

    static void install() {
        System.setProperty("flatlaf.useNativeLibrary", "false");
        FlatLightLaf.setup();
        UIManager.put("defaultFont", new javax.swing.plaf.FontUIResource(font(13, false)));
        UIManager.put("Panel.background", WHITE);
        UIManager.put("TabbedPane.background", WHITE);
        UIManager.put("TextArea.inactiveBackground", WHITE);
        UIManager.put("TextArea.background", WHITE);
        UIManager.put("TabbedPane.contentAreaColor", LINE);
        UIManager.put("TabbedPane.tabSeparatorColor", LINE);
        UIManager.put("OptionPane.background", WHITE);
        UIManager.put("Label.foreground", INK);
        UIManager.put("Button.foreground", INK);
        UIManager.put("Button.background", WHITE);
        UIManager.put("Button.hoverBackground", new Color(0xEAF1FF));
        UIManager.put("Button.pressedBackground", new Color(0xD7E6FF));
        UIManager.put("Button.arc", 14);
        UIManager.put("Component.arc", 14);
        UIManager.put("TextComponent.arc", 14);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.focusColor", BLUE);
        UIManager.put("Component.borderColor", new Color(0xD4DDEB));
        UIManager.put("Component.accentColor", BLUE);
        UIManager.put("TableHeader.background", new Color(0xF6F8FC));
        UIManager.put("TableHeader.foreground", MUTED);
        UIManager.put("TableHeader.separatorColor", new Color(0xF6F8FC));
        UIManager.put("TableHeader.bottomSeparatorColor", LINE);
        UIManager.put("Table.selectionBackground", new Color(0xE4EEFF));
        UIManager.put("Table.selectionForeground", BLUE);
        UIManager.put("List.selectionBackground", new Color(0xE6EFFF));
        UIManager.put("List.selectionForeground", BLUE);
        UIManager.put("List.cellHeight", 32);
        UIManager.put("ScrollBar.width", 11);
        UIManager.put("ScrollBar.thumbArc", 10);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2,2,2,2));
        UIManager.put("ScrollBar.track", WHITE);
        UIManager.put("ScrollPane.smoothScrolling", true);
        UIManager.put("TabbedPane.underlineColor", BLUE);
        UIManager.put("TabbedPane.selectedForeground", BLUE);
        UIManager.put("TabbedPane.tabHeight", 38);
        UIManager.put("TabbedPane.tabSelectionHeight", 2);
        UIManager.put("TabbedPane.showContentSeparator", false);
        UIManager.put("TabbedPane.hoverColor", new Color(0xEFF4FF));
        UIManager.put("SplitPaneDivider.gripDotCount", 3);
        UIManager.put("OptionPane.buttonMinimumWidth", 82);
        UIManager.put("Button.minimumHeight", 32);
    }

    static Font font(int size, boolean bold) { return new Font("Malgun Gothic", bold ? Font.BOLD : Font.PLAIN, size); }
    static JLabel label(String value, int size, boolean bold, Color color) {
        JLabel result = new JLabel(value);
        result.setFont(font(size,bold));
        result.setForeground(color);
        return result;
    }
    static JPanel row(int align, int gap) {
        JPanel panel = new JPanel(new FlowLayout(align, gap, 0));
        panel.setOpaque(false);
        return panel;
    }
    static JPanel clear(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }
    static JScrollPane scroll(Component c) {
        JScrollPane sc = new JScrollPane(c);
        sc.setBorder(new EmptyBorder(0,0,0,0));
        sc.getViewport().setBackground(WHITE);
        return sc;
    }
    static Color mix(Color a, Color b, float ratio) {
        return new Color(Math.round(a.getRed()+(b.getRed()-a.getRed())*ratio),
            Math.round(a.getGreen()+(b.getGreen()-a.getGreen())*ratio),
            Math.round(a.getBlue()+(b.getBlue()-a.getBlue())*ratio));
    }
    static Graphics2D smooth(Graphics graphics) {
        Graphics2D g = (Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    static final class Brand implements Icon {
        private static final BufferedImage source = load();
        private final int width;
        Brand() { this(163); }
        Brand(int width) { this.width = width; }
        private static BufferedImage load() {
            try { return ImageIO.read(Objects.requireNonNull(Style.class.getResource("/filesense/brand.png"))); }
            catch (IOException ex) { throw new IllegalStateException(ex); }
        }
        public int getIconWidth() { return width; }
        public int getIconHeight() { return Math.round((float)width * source.getHeight()/source.getWidth()); }
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D copy = smooth(g);
            copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            copy.drawImage(source,x,y,getIconWidth(),getIconHeight(),null);
            copy.dispose();
        }
        Image windowIcon() {
            int side = source.getHeight();
            BufferedImage icon = new BufferedImage(side,side,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = icon.createGraphics();
            g.drawImage(source,side/6,0,side/6+source.getWidth()*23/100,side,0,0,source.getWidth()*23/100,side,null);
            g.dispose();
            return icon;
        }
    }

    static class Card extends JPanel {
        Card(LayoutManager layout, int y, int x) {
            super(layout);
            setOpaque(false);
            setBorder(new EmptyBorder(y,x,y,x));
        }
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = smooth(graphics);
            surface(g, getWidth(), getHeight(), WHITE, LINE, 18);
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    static void surface(Graphics2D g, int w, int h, Color fill, Color line, int arc) {
        var shape = new RoundRectangle2D.Float(0.5f,0.5f,w-1f,h-1f,arc,arc);
        g.setColor(fill);
        g.fill(shape);
        g.setColor(line);
        g.draw(shape);
    }

    // Restart from the current value when the pointer reverses direction.
    static final class Motion {
        private final Timer timer;
        private float value, target;
        Motion(JComponent owner) {
            timer = new Timer(15, e -> {
                value += (target-value)*.32f;
                if (Math.abs(target-value)<.018f) {
                    value=target;
                    ((Timer)e.getSource()).stop();
                }
                owner.repaint();
            });
        }
        void to(float level) {
            if (target == level && timer.isRunning()) return;
            if (target == level && value == level) return;
            target = level;
            if (!timer.isRunning()) timer.start();
        }
        void press() { value=1; }
        float value() { return value; }
    }

    enum Tone { QUIET, OUTLINE, PRIMARY, SOFT }
    static final class Button extends JButton {
        private final Motion hover = new Motion(this);
        private final Tone tone;
        private final Color accent;
        Button(String title, String icon, Tone tone, Color accent, Runnable action) {
            super(title);
            this.tone = tone;
            this.accent = accent;
            setContentAreaFilled(false);
            setOpaque(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(font(13,tone != Tone.QUIET));
            setForeground(tone == Tone.PRIMARY ? WHITE : tone == Tone.QUIET ? INK : accent);
            setIconTextGap(7);
            if (!icon.isEmpty()) setIcon(new Glyph(icon,17,null));
            int x = title.isEmpty() ? 8 : tone == Tone.QUIET ? 10 : 14;
            setBorder(new EmptyBorder(7,x,7,x));
            getModel().addChangeListener(e -> {
                ButtonModel m = getModel();
                if (m.isPressed() && m.isArmed()) hover.press();
                hover.to(!isEnabled() ? 0 : m.isPressed() && m.isArmed() ? 1 : m.isRollover() ? .58f : 0);
                repaint();
            });
            addActionListener(e -> action.run());
        }
        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(d.width,Math.max(34,d.height));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = smooth(graphics);
            float amount = hover.value();
            boolean pressed = getModel().isPressed() && getModel().isArmed();
            Color background = switch (tone) {
                case PRIMARY -> mix(accent, INK, amount*.40f);
                case SOFT -> mix(WHITE,accent,.065f+amount*.14f);
                default -> mix(WHITE,accent,amount*.12f);
            };
            if (!isEnabled()) background = new Color(0xF7F8FB);
            Color edge = hasFocus() && isFocusPaintedByKeyboard() ? BLUE
                : tone == Tone.OUTLINE ? mix(LINE,accent,amount*.66f) : background;
            surface(g,getWidth(),getHeight(),background,edge,13);
            if (pressed) g.translate(0,1);
            super.paintComponent(g);
            g.dispose();
        }
        private boolean isFocusPaintedByKeyboard() { return !getModel().isRollover(); }
    }

    static Button button(String key, String icon, Tone tone, Runnable action) {
        return new Button(text(key),icon,tone,BLUE,action);
    }
    static Button tool(String key, String icon, Runnable action) {
        Button b = new Button("",icon,Tone.QUIET,BLUE,action);
        b.setToolTipText(text(key));
        b.getAccessibleContext().setAccessibleName(text(key));
        return b;
    }
}
