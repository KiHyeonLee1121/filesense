package filesense;

import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import static filesense.Domain.*;

public final class CoreTest {
    private static int checks;
    public static void main(String[] args) throws Exception {
        Path base = Path.of("data", "test-" + UUID.randomUUID());
        Files.createDirectories(base.resolve("workspace/sub"));
        Path root = base.resolve("workspace");
        Files.writeString(root.resolve("a.txt"), "original");
        Files.writeString(root.resolve("b.tmp"), "temporary");
        Files.writeString(root.resolve("c.txt"), "third");
        FileService service = new FileService(base);
        check(service.list("").size() == 4, "listing includes generated entries");
        for (String bad : List.of("../outside", "/absolute", "C:/outside", "C:relative", "\\\\host\\share", "sub/../../a", "a.txt:stream", "sub/../a.txt")) {
            expectFailure(() -> service.policy().resolve(bad), "reject " + bad);
        }
        check(!service.classify(List.of("sub"), Category.DELETE, false).get(0).success(), "folder queue blocked");
        check(service.classify(List.of("a.txt"), Category.DELETE, false).get(0).success(), "queue add");
        check(Files.exists(root.resolve("a.txt")), "queue leaves original");
        check(!service.classify(List.of("a.txt"), Category.DELETE, false).get(0).success(), "duplicate queue blocked");
        service.classify(List.of("a.txt"), Category.NEEDED, false);
        check(service.entry("a.txt").operation() == Operation.PROTECTED, "protect removes queue");
        check(!service.classify(List.of("a.txt"), Category.DELETE, false).get(0).success(), "protected queue blocked");
        check(!service.classify(List.of("a.txt"), Category.UNKNOWN, false).get(0).success(), "unprotect requires confirmation");
        FileService restored = new FileService(base);
        check(restored.entry("a.txt").category() == Category.NEEDED, "protection persisted");
        check(!service.classify(List.of("A.TXT"), Category.DELETE, false).get(0).success(), "case alias cannot bypass protection");
        check(!restored.history().isEmpty(), "history persisted");
        service.classify(List.of("a.txt"), Category.NONE, true);
        service.classify(List.of("a.txt", "b.tmp"), Category.DELETE, false);
        DeleteService failed = new DeleteService(service, p -> false, () -> true);
        var first = failed.preflight();
        check(first.accepted().size() == 2, "preflight accepts unchanged");
        failed.cancel(first);
        check(Files.exists(root.resolve("a.txt")), "cancel preserves file");
        check(failed.execute(first).isEmpty(), "cancel invalidates approval");
        var approval = failed.preflight();
        FileTime originalTime = Files.getLastModifiedTime(root.resolve("a.txt"));
        Files.writeString(root.resolve("a.txt"), "replaced");
        Files.setLastModifiedTime(root.resolve("a.txt"), originalTime);
        var outcomes = failed.execute(approval);
        check(outcomes.size() == 2 && outcomes.stream().noneMatch(Outcome::success), "changed and failed items retained");
        check(outcomes.stream().anyMatch(o -> o.code().equals("CHANGED")), "hash detects same-size/time replacement");
        check(service.entry("b.tmp").operation() == Operation.FAILED, "trash failure recorded");
        check(service.queued().size() == 2, "failure remains in queue");
        check(failed.execute(approval).isEmpty(), "approval cannot replay");
        var pre = failed.preflight();
        check(pre.excluded().stream().anyMatch(o -> o.code().equals("CHANGED")), "restored fingerprint not refreshed silently");
        failed.cancel(pre);
        service.classify(List.of("a.txt"), Category.UNKNOWN, false);
        service.classify(List.of("a.txt"), Category.DELETE, false);
        var removedApproval = failed.preflight();
        Files.move(root.resolve("a.txt"), root.resolve("moved.txt"));
        check(failed.execute(removedApproval).stream().anyMatch(o -> !o.success()), "missing file blocked");
        check(service.cancelQueue(List.of("a.txt")).get(0).success(), "missing file queue can be cancelled");
        service.classify(List.of("b.tmp"), Category.NEEDED, false);
        check(failed.preflight().accepted().isEmpty(), "protected removed from queue");
        service.classify(List.of("c.txt"), Category.DELETE, false);
        DeleteService unsupported = new DeleteService(service, p -> { throw new AssertionError("must not call unsupported trash"); }, () -> false);
        check(unsupported.preflight().accepted().isEmpty(), "unsupported trash excluded");
        Files.writeString(base.resolve("state/state.dat"), "broken state");
        FileService damaged = new FileService(base);
        check(damaged.readOnly(), "corruption locks mutations");
        check(!damaged.classify(List.of("c.txt"), Category.DELETE, false).get(0).success(), "corruption cannot erase protection");
        System.out.println("CoreTest PASS " + checks + " checks; fixtures=" + base);
    }
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static void expectFailure(Throwing action, String message) throws Exception {
        boolean failed = false; try { action.run(); } catch (Exception e) { failed = true; }
        check(failed, message);
    }
    interface Throwing { void run() throws Exception; }
}
