package filesense;

import java.net.*;
import java.nio.file.*;
import java.security.Permission;
import java.util.*;
import static filesense.Domain.*;

@SuppressWarnings("removal")
public final class OfflineTest {
    public static void main(String[] args) throws Exception {
        System.setSecurityManager(new SecurityManager() {
            @Override public void checkPermission(Permission permission) { }
            @Override public void checkConnect(String host, int port) { throw new SecurityException("TEST_NETWORK_DENIED"); }
            @Override public void checkListen(int port) { throw new SecurityException("TEST_NETWORK_DENIED"); }
        });
        boolean blocked = false;
        try (Socket ignored = new Socket("127.0.0.1", 9)) { } catch (SecurityException e) { blocked = true; }
        CoreTest.check(blocked, "network guard enforced");
        Path project = App.locateProject();
        Path temp = Files.createTempDirectory(project.resolve("data"),"test-offline-");
        Files.writeString(Files.createDirectory(temp.resolve("workspace")).resolve("welcome.txt"),"offline");
        FileService files = new FileService(temp);
        CoreTest.check(!files.list("").isEmpty(), "relocated first startup lists fixtures");
        files.saveSettings(new Settings(Set.of("development"), "large", true));
        CoreTest.check(files.classify(List.of("welcome.txt"), Category.NEEDED, false).get(0).success(), "offline protection");
        CoreTest.check(new FileService(temp).entry("welcome.txt").category() == Category.NEEDED, "offline restart restore");
        try (SemanticAnalyzer model = SemanticAnalyzer.open(project.resolve("models"), new Dictionary())) {
            CoreTest.check(model.available(), "relocated offline model load");
            var match = model.analyze(Dictionary.query("settings/renderer_preferences_01.bin"));
            CoreTest.check(match.accepted() && match.candidates().get(0).id().equals("rendering"), "actual filename retrieval offline");
            System.out.printf(Locale.ROOT, "OFFLINE_FILENAME score=%.5f margin=%.5f ms=%.2f%n", match.candidates().get(0).score(), match.margin(), match.millis());
        }
        System.out.println("OfflineTest PASS relocated project, fresh state, JVM sockets denied, actual ONNX inference");
    }
}
