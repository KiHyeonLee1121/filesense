package filesense;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import static java.awt.GraphicsDevice.WindowTranslucency.*;
import static filesense.Messages.text;
import static filesense.Startup.Phase;
import static filesense.Style.*;

final class LaunchWindow extends JWindow {
    private static final long serialVersionUID = 1L;
    private final Panel panel = new Panel();
    private final Timer timer = new Timer(16, e -> tick());
    private boolean fade;
    private long started;
    private long lastFrame;
    private long finishing;
    private Runnable reveal;

    LaunchWindow() {
        setContentPane(panel);
        setIconImage(panel.logo.windowIcon());
        setSize(464, 268);
        setLocationRelativeTo(null);
        var device = getGraphicsConfiguration().getDevice();
        try {
            if (device.isWindowTranslucencySupported(PERPIXEL_TRANSPARENT))
                setShape(new RoundRectangle2D.Double(0,0,getWidth(),getHeight(),26,26));
        } catch (UnsupportedOperationException | IllegalComponentStateException ignored) { }
        fade = device.isWindowTranslucencySupported(TRANSLUCENT);
        opacity(.01f);
    }

    void begin() {
        started = lastFrame = System.nanoTime();
        setVisible(true);
        timer.start();
    }

    void stage(Phase phase) {
        if (phase.fraction < panel.phase.fraction || reveal != null) return;
        panel.phase = phase;
        panel.caption.setText(text("splash." + phase));
        panel.repaint();
    }

    void finish(Phase result, Runnable showMain) {
        stage(result);
        reveal = showMain;
        finishing = System.nanoTime();
    }

    private void opacity(float value) {
        if (!fade) return;
        try { setOpacity(Math.max(.01f, Math.min(1f,value))); }
        catch (UnsupportedOperationException | IllegalComponentStateException e) { fade = false; }
    }

    private void tick() {
        long now = System.nanoTime();
        double elapsed = (now-started)/1_000_000d;
        double delta = (now-lastFrame)/1_000_000d;
        lastFrame = now;
        panel.position += (panel.phase.fraction-panel.position) * (1-Math.exp(-delta/85));
        panel.light = (elapsed % 1350)/1350;
        if (reveal == null) {
            if (elapsed < 240 || getOpacity() < 1f) opacity((float)(elapsed/190));
        } else {
            double end = (now-finishing)/1_000_000d;
            if (end >= 155) panel.position = 1;
            if (end >= 385) {
                Runnable next = reveal;
                reveal = null;
                dispose();
                next.run();
                return;
            }
            opacity((float)(1-Math.max(0,end-205)/180));
        }
        panel.repaint();
    }

    @Override public void dispose() {
        timer.stop();
        super.dispose();
    }

    static final class Panel extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Brand logo = new Brand(216);
        private final JLabel caption = label(text("splash.SYSTEM"),14,false,INK);
        private Phase phase = Phase.SYSTEM;
        private double position;
        private double light;

        Panel() {
            super(null);
            setBackground(WHITE);
            JLabel brand = new JLabel(logo);
            brand.getAccessibleContext().setAccessibleName("FileSense");
            brand.setBounds(0,41,464,76);
            add(brand);
            caption.setHorizontalAlignment(SwingConstants.CENTER);
            caption.setBounds(12,137,440,28);
            add(caption);
            JLabel footer = label(text("splash.footer"),12,false,MUTED);
            footer.setHorizontalAlignment(SwingConstants.CENTER);
            footer.setBounds(0,215,464,24);
            add(footer);
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = smooth(graphics);
            surface(g,getWidth(),getHeight(),WHITE,LINE,26);
            int width = 312;
            int x = (getWidth()-width)/2;
            g.setColor(new Color(0xE8EFFB));
            g.fillRoundRect(x,179,width,5,5,5);
            int filled = (int)Math.round(width*position);
            if (filled > 0) {
                g.clip(new RoundRectangle2D.Float(x,179,filled,5,5,5));
                g.setColor(BLUE);
                g.fillRect(x,179,filled,5);
                if (position < 1) {
                    float center = (float)(x-55+(filled+110)*light);
                    g.setPaint(new LinearGradientPaint(center-55,0,center+55,0,
                        new float[]{0,.5f,1},new Color[]{BLUE,new Color(0x78A6FF),BLUE}));
                    g.fillRect(x,179,filled,5);
                }
            }
            g.dispose();
        }
    }
}
