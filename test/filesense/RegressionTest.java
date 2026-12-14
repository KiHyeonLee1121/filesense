package filesense;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static filesense.Domain.*;

public final class RegressionTest {
    private static int failed;
    public static void main(String[] args) throws Exception {
        run("case-only external rename preserves protection", () -> {
            Path base = fixture(); FileService files = new FileService(base);
            files.classify(List.of("a.txt"), Category.NEEDED, false);
            Files.move(base.resolve("workspace/a.txt"), base.resolve("workspace/intermediate.txt"));
            Files.move(base.resolve("workspace/intermediate.txt"), base.resolve("workspace/A.TXT"));
            CoreTest.check(!files.classify(List.of("A.TXT"), Category.DELETE, false).get(0).success(), "case-only renamed protection");
            CoreTest.check(new FileService(base).entry("A.TXT").category() == Category.NEEDED, "case protection survives restart");
            Files.createDirectories(base.resolve("workspace/sub")); Files.writeString(base.resolve("workspace/sub/child.txt"), "child");
            files.classify(List.of("sub/child.txt"), Category.NEEDED, false);
            Files.move(base.resolve("workspace/sub"), base.resolve("workspace/intermediate")); Files.move(base.resolve("workspace/intermediate"), base.resolve("workspace/SUB"));
            CoreTest.check(new FileService(base).entry("SUB/child.txt").category() == Category.NEEDED, "parent case protection survives restart");
        });
        run("requeue invalidates old approval", () -> {
            Path base = fixture(); FileService files = new FileService(base);
            files.classify(List.of("a.txt"), Category.DELETE, false);
            DeleteService deletion = new DeleteService(files, p -> { throw new AssertionError("stale approval called trash"); }, () -> true);
            var approval = deletion.preflight(); files.cancelQueue(List.of("a.txt")); files.classify(List.of("a.txt"), Category.DELETE, false);
            CoreTest.check(deletion.execute(approval).stream().noneMatch(Outcome::success), "old approval rejected");
            var protectedApproval = deletion.preflight(); files.classify(List.of("a.txt"), Category.NEEDED, false); files.classify(List.of("a.txt"), Category.NONE, true); files.classify(List.of("a.txt"), Category.DELETE, false);
            CoreTest.check(deletion.execute(protectedApproval).stream().noneMatch(Outcome::success), "protection cycle expires approval");
        });
        run("missing primary with backup enters recovery", () -> {
            Path base = fixture(); FileService files = new FileService(base);
            files.classify(List.of("a.txt"), Category.NEEDED, false); files.saveSettings(Settings.defaults());
            Files.move(base.resolve("state/state.dat"), base.resolve("state/saved-primary.dat"));
            CoreTest.check(new FileService(base).readOnly(), "backup signals missing primary");
            Files.writeString(base.resolve("state/state.bak"), "broken backup");
            CoreTest.check(new FileService(base).readOnly(), "corrupt backup also signals missing primary");
        });
        run("UI snapshots do not block during trash", () -> {
            Path base = fixture(); FileService files = new FileService(base); files.classify(List.of("a.txt"), Category.DELETE, false);
            CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
            DeleteService deletion = new DeleteService(files, p -> { entered.countDown(); release.await(); return false; }, () -> true);
            var approval = deletion.preflight(); ExecutorService pool = Executors.newFixedThreadPool(2);
            try {
                Future<?> operation = pool.submit(() -> deletion.execute(approval)); entered.await(5, TimeUnit.SECONDS);
                Future<?> read = pool.submit(() -> { try { javax.swing.SwingUtilities.invokeAndWait(() -> { files.entry("a.txt"); files.entries(); files.settings(); files.history(); files.queued(); }); } catch (Exception e) { throw new RuntimeException(e); } });
                try { read.get(300, TimeUnit.MILLISECONDS); } finally { release.countDown(); operation.get(5, TimeUnit.SECONDS); }
            } finally { release.countDown(); pool.shutdownNow(); }
        });
        if (failed > 0) throw new AssertionError("Regression failures=" + failed);
        System.out.println("RegressionTest PASS 4 safety/liveness regressions");
    }
    private static Path fixture() throws Exception { Path base = Path.of("data", "test-regression-" + UUID.randomUUID()); Files.createDirectories(base.resolve("workspace")); Files.writeString(base.resolve("workspace/a.txt"), "generated fixture"); return base; }
    private static void run(String name, CoreTest.Throwing action) { try { action.run(); System.out.println("PASS " + name); } catch (Throwable e) { failed++; System.out.println("FAIL " + name + " : " + e); } }
}
