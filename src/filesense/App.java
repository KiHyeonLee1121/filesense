package filesense;

import javax.swing.*;
import java.awt.Font;
import java.nio.channels.*;
import java.nio.file.*;

public final class App {
    private static FileChannel lockChannel;
    private static FileLock lock;
    private App() {}
    public static void main(String[] args) {
        try {
            Path project = locateProject();
            Files.createDirectories(project.resolve("data/state")); PathPolicy.checkChain(project.resolve("data/state"));
            Path lockPath = project.resolve("data/state/app.lock");
            if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS)) PathPolicy.checkChain(lockPath);
            lockChannel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            lock = lockChannel.tryLock(); if (lock == null) throw new Failure("APP_RUNNING");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> { try { if (lock != null) lock.release(); lockChannel.close(); } catch (Exception ignored) { } }));
            FileService files = new FileService(project.resolve("data")); Dictionary dictionary = new Dictionary();
            if (args.length > 0 && args[0].equals("--check")) { System.out.println("STARTUP_OK files=" + files.list("").size() + " trashSupported=" + DeleteService.desktopSupported()); return; }
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            Font font = new Font("Malgun Gothic", Font.PLAIN, 13); for (Object key : UIManager.getDefaults().keySet()) if (UIManager.get(key) instanceof javax.swing.plaf.FontUIResource) UIManager.put(key, new javax.swing.plaf.FontUIResource(font));
            UIManager.put("OptionPane.okButtonText", Messages.text("dialog.ok")); UIManager.put("OptionPane.cancelButtonText", Messages.text("dialog.cancel"));
            SwingUtilities.invokeLater(() -> new MainFrame(project, files, dictionary).setVisible(true));
        } catch (Exception | LinkageError e) {
            String code = e instanceof Exception ex ? Failure.code(ex) : "PATH_UNVERIFIED";
            System.err.println(code + ": " + e.getClass().getSimpleName());
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null, Messages.error(code), "FileSense", JOptionPane.ERROR_MESSAGE));
        }
    }
    static Path locateProject() throws Exception {
        Path location = Path.of(App.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath();
        Path current = Files.isRegularFile(location) ? location.getParent() : location;
        for (int i = 0; current != null && i < 5; i++, current = current.getParent()) if (Files.isDirectory(current.resolve("data/workspace"))) return current;
        throw new Failure("PATH_UNVERIFIED");
    }
}
