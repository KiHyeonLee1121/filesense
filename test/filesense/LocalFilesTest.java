package filesense;

import java.nio.file.*;
import java.util.*;
import static filesense.CoreTest.check;
import static filesense.Domain.*;

public class LocalFilesTest {
    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory(Path.of("data").toAbsolutePath(),"test-local-");
        Path app = Files.createDirectories(base.resolve("app"));
        Path home = Files.createDirectories(base.resolve("user"));
        Path downloads = Files.createDirectories(home.resolve("Downloads"));
        Path nested = Files.createDirectories(downloads.resolve("nested"));
        Path f = Files.writeString(downloads.resolve("user.ini"),"[app]\nlang=ko\n");
        Path second = Files.copy(f,nested.resolve("copy.ini"));
        Files.copy(f,home.resolve("outside.ini"));
        LocalPaths guard = new LocalPaths(app,home);
        var files = new FileService(app,guard);
        String key = guard.relative(f);
        check(guard.resolve(files.initialFolder()).equals(downloads),"real initial folder");
        check(files.list(files.initialFolder()).size()==2,"folder and file");
        check(guard.resolve(guard.relative(home)).equals(home),"folder selection");
        check(guard.resolve(guard.relative(home.getRoot())).equals(home.getRoot()),"drive root");
        for (String input : List.of(key+"/../foo",guard.relative(base)+"/app","//server/share","../file","C:relative")) {
            try { guard.resolve(input); throw new AssertionError("blocked path accepted"); }
            catch (Failure expected) { check(expected.getMessage().equals("OUTSIDE_ROOT"),"blocked path"); }
        }
        check(files.classify(List.of(key),Category.NEEDED,false).get(0).success(),"protect");
        files = new FileService(app,new LocalPaths(app,home));
        check(files.entry(guard.relative(f)).category()==Category.NEEDED,"preserve across restart");
        check(!files.classify(List.of(key),Category.DELETE,false).get(0).success(),"protected");
        var report = new DuplicateScan(files,files.initialFolder()).run(n->{});
        check(report.groups().size()==1 && report.groups().get(0).copies().size()==2,"scan scope");
        String key2 = guard.relative(second);
        check(files.classify(List.of(key2),Category.DELETE,false).get(0).success(),"queue");
        check(files.queued().equals(List.of(key2)) && Files.mismatch(f,second)==-1,"no change");
        check(files.cancelQueue(List.of(key2)).get(0).success(),"cancel");
        check(new LocalPaths(app,nested).start().equals(guard.relative(nested)),"home fallback");
        System.out.println("LocalFilesTest PASS real paths, exclusions, scan scope, protection, queue");
    }
}
