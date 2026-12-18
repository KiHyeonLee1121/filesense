package filesense;

import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.*;
import static filesense.CoreTest.check;

public final class InteractionTest {
    private static JButton button;
    private static final AtomicInteger clicks = new AtomicInteger();

    private static int color() throws Exception {
        var pixel = new AtomicInteger();
        SwingUtilities.invokeAndWait(() -> {
            var image = new BufferedImage(160, 40, BufferedImage.TYPE_INT_RGB);
            var g = image.createGraphics();
            button.paint(g);
            g.dispose();
            pixel.set(image.getRGB(9,20));
        });
        return pixel.get();
    }

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Style.install();
            check(new Style.Brand().getIconWidth() > 0, "bundled brand");
            button = Style.button("nav.duplicates","copy",Style.Tone.PRIMARY, clicks::incrementAndGet);
            button.setSize(160,40);
        });
        int base = color();
        SwingUtilities.invokeAndWait(() -> button.getModel().setRollover(true));
        Thread.sleep(350);
        int hover = color();
        check(hover != base,"hover feedback");
        SwingUtilities.invokeAndWait(() -> {
            button.getModel().setArmed(true);
            button.getModel().setPressed(true);
        });
        check(color() != hover,"press feedback");
        SwingUtilities.invokeAndWait(() -> {
            button.getModel().setPressed(false);
            button.getModel().setArmed(false);
            button.getModel().setRollover(false);
        });
        Thread.sleep(450);
        check(color() == base && clicks.get() == 1,"release and single action");
        System.out.println("InteractionTest PASS logo, rollover, press, release and single activation");
    }
}
