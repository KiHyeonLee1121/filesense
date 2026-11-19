package filesense;

import java.nio.file.*;
import java.util.*;
import static filesense.Domain.*;

public final class WindowsIntegrationTest {
    public static void main(String[] args) throws Exception {
        Path base = Path.of(args[0]); FileService files = new FileService(base);
        CoreTest.expectFailure(() -> files.policy().resolve("junction/external.txt"), "intermediate junction blocked");
        CoreTest.expectFailure(() -> files.policy().resolve("junction"), "final junction blocked");
        CoreTest.check(!files.classify(List.of("junction/external.txt"), Category.DELETE, false).get(0).success(), "junction cannot enqueue");
        String testName = "filesense-trash-test-" + UUID.randomUUID() + ".txt";
        Path target = base.resolve("workspace").resolve(testName);
        Files.writeString(target, "Generated FileSense recycle-bin integration test. Safe to discard.");
        Files.writeString(base.resolve("trash-test-name.txt"), testName);
        CoreTest.check(DeleteService.desktopSupported(), "real Windows trash supported");
        CoreTest.check(files.classify(List.of(testName), Category.DELETE, false).get(0).success(), "queue generated trash test");
        DeleteService trash = new DeleteService(files);
        var approval = trash.preflight(); CoreTest.check(approval.accepted().size() == 1, "real preflight");
        var result = trash.execute(approval);
        CoreTest.check(result.size() == 1 && result.get(0).success(), "real Desktop.moveToTrash succeeds");
        CoreTest.check(!Files.exists(target), "original absent after trash");
        CoreTest.check(files.entry(testName).operation() == Operation.COMPLETED, "real result recorded");
        CoreTest.check(Files.readString(base.resolve("outside/external.txt")).equals("outside fixture"), "junction target untouched");
        Files.writeString(base.resolve("workspace/first.txt"), "first"); Files.writeString(base.resolve("workspace/second.txt"), "second");
        files.classify(List.of("first.txt", "second.txt"), Category.DELETE, false);
        DeleteService mixed = new DeleteService(files, p -> p.getFileName().toString().equals("first.txt") && java.awt.Desktop.getDesktop().moveToTrash(p.toFile()), () -> true);
        var mixedResult = mixed.execute(mixed.preflight());
        CoreTest.check(mixedResult.stream().filter(Outcome::success).count() == 1, "mixed result success count");
        CoreTest.check(mixedResult.stream().filter(o -> !o.success()).count() == 1, "mixed result failure count");
        CoreTest.check(files.queued().equals(List.of("second.txt")), "only failed file remains queued");
        System.out.println("WindowsIntegrationTest PASS real trash, junction boundary, partial success; testFile=" + testName);
    }
}
