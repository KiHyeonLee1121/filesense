package filesense;

import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import static filesense.Domain.*;
import static filesense.CoreTest.check;

public final class DuplicateTest {
    public static void main(String[] args) throws Exception {
        Path root = Path.of("data","test-dup-" + UUID.randomUUID());
        Path dir = root.resolve("workspace");
        Files.createDirectories(dir.resolve("sub"));
        Path a = Files.writeString(dir.resolve("a.txt"), "same");
        Files.setLastModifiedTime(a, FileTime.fromMillis(1600000000000L));
        Files.copy(a, dir.resolve("sub/b.txt"));
        Files.writeString(dir.resolve("c.txt"), "diff");
        Files.writeString(dir.resolve("empty.txt"), "");
        Files.writeString(dir.resolve("empty2.txt"), "");
        FileService files = new FileService(root);
        var scan = new DuplicateScan(files);
        var report = scan.run(n -> {});
        check(report.groups().size() == 1 && report.redundant() == 4 && report.skipped() == 2, "hash and size");
        check(report.groups().get(0).copies().get(0).file().path().equals("a.txt"), "earlier date");
        check(files.history().isEmpty() && files.queued().isEmpty(), "read only");
        check(files.classify(List.of("sub/b.txt"),Category.NEEDED,false).get(0).success(),"protect");
        Files.createLink(dir.resolve("linked.txt"), a);
        var again = scan.run(n -> {});
        check(again.aliases() == 1 && again.redundant() == 4, "hard link");
        var copies = again.groups().get(0).copies();
        check(copies.get(0).file().path().equals("sub/b.txt"), "protect priority");
        Files.writeString(a,"edit");
        check(!scan.current(copies.get(1)), "stale");
        check(scan.run(n -> {}).groups().isEmpty(),"only aliases");
        Thread.currentThread().interrupt();
        try { scan.run(n -> {}); throw new AssertionError("cancel ignored"); }
        catch (Failure e) { check("CANCELLED".equals(e.getMessage()),"cancel"); }
        finally { Thread.interrupted(); }
        System.out.println("DuplicateTest PASS");
    }
}
