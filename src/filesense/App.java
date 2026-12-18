package filesense;

import javax.swing.*;
import java.nio.channels.*;
import java.nio.file.*;

public final class App {
    private static FileChannel lockChannel;
    private static FileLock lock;
    private App() {}
    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--check")) {
            try {
                FileService files = FileService.desktop(openProject());
                new Dictionary();
                System.out.println("STARTUP_OK files=" + files.list(files.initialFolder()).size() + " trashSupported=" + DeleteService.desktopSupported());
            } catch (Exception | LinkageError e) {
                System.err.println(code(e));
                System.exit(1);
            }
            return;
        }
        SwingUtilities.invokeLater(App::launch);
    }

    private static Path openProject() throws java.io.IOException, java.net.URISyntaxException {
        Path project = locateProject();
        Files.createDirectories(project.resolve("data/state"));
        PathPolicy.checkChain(project.resolve("data/state"));
        Path lockPath = project.resolve("data/state/app.lock");
        if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS)) PathPolicy.checkChain(lockPath);
        lockChannel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        lock = lockChannel.tryLock();
        if (lock == null) throw new Failure("APP_RUNNING");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { lock.release(); lockChannel.close(); } catch (Exception ignored) { }
        }));
        return project;
    }

    private static void launch() {
        LaunchWindow splash;
        try {
            Style.install();
            UIManager.put("OptionPane.okButtonText", Messages.text("dialog.ok"));
            UIManager.put("OptionPane.cancelButtonText", Messages.text("dialog.cancel"));
            splash = new LaunchWindow();
            splash.begin();
        } catch (Exception | LinkageError e) {
            report(e);
            return;
        }
        new SwingWorker<Startup, Startup.Phase>() {
            @Override protected Startup doInBackground() throws Exception {
                return Startup.prepare(openProject(),this::publish);
            }
            @Override protected void process(java.util.List<Startup.Phase> stages) {
                for (var phase : stages) splash.stage(phase);
            }
            @Override protected void done() {
                Startup ready = null;
                MainFrame frame = null;
                try {
                    ready = get();
                    frame = new MainFrame(ready);
                    frame.addNotify();
                    frame.validate();
                    MainFrame prepared = frame;
                    splash.finish(ready.models().result(),() -> prepared.setVisible(true));
                } catch (Exception | LinkageError e) {
                    splash.dispose();
                    if (frame != null && frame.isDisplayable()) frame.dispose();
                    else if (ready != null) ready.models().close();
                    report(e instanceof java.util.concurrent.ExecutionException ? e.getCause() : e);
                }
            }
        }.execute();
    }

    private static String code(Throwable e) {
        return e instanceof Exception ex ? Failure.code(ex) : "PATH_UNVERIFIED";
    }
    private static void report(Throwable e) {
        System.err.println(code(e) + ": " + e.getClass().getSimpleName());
        JOptionPane.showMessageDialog(null, Messages.error(code(e)), "FileSense", JOptionPane.ERROR_MESSAGE);
    }

    static Path locateProject() throws java.io.IOException, java.net.URISyntaxException {
        Path location = Path.of(App.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath();
        Path current = Files.isRegularFile(location) ? location.getParent() : location;
        for (int i = 0; current != null && i < 5; i++, current = current.getParent()) if (Files.isDirectory(current.resolve("lib")) && (Files.isRegularFile(current.resolve("dist/FileSense.jar")) || Files.isDirectory(current.resolve("src/filesense")))) return current;
        throw new Failure("PATH_UNVERIFIED");
    }
}
