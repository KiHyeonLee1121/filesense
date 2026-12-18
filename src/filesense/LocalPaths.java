package filesense;

import com.sun.jna.Native;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

// Absolute local keys keep a file's protection intact when opening a different folder.
final class LocalPaths extends PathPolicy {
    private interface Windows extends StdCallLibrary {
        int GetDriveTypeW(WString path);
    }
    private static final Windows API = Native.load("kernel32",Windows.class);
    private final Map<Path,PathPolicy> volumes = new ConcurrentHashMap<>();
    private final Set<Path> excluded = new HashSet<>();
    private final String start;

    LocalPaths(Path project, Path home) throws IOException {
        super(home.getRoot());
        excluded.add(project.toRealPath());
        for (String key : List.of("SystemRoot","ProgramFiles","ProgramFiles(x86)","ProgramData")) {
            String value = System.getenv(key);
            if (value != null) excluded.add(Path.of(value).toAbsolutePath().normalize());
        }
        String first;
        try { first = initial(home.resolve("Downloads")); }
        catch (IOException e) { first = initial(home); }
        start = first;
    }
    private String initial(Path path) throws IOException {
        String key = relative(path);
        if (!Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(path)) throw new Failure("ACCESS_DENIED");
        return key;
    }
    String start() { return start; }

    private PathPolicy volume(Path path) throws IOException {
        Path root = path.getRoot();
        if (!path.isAbsolute() || root == null || !root.toString().matches("[A-Za-z]:\\\\")
                || !path.normalize().equals(path)) throw new Failure("OUTSIDE_ROOT");
        PathPolicy policy = volumes.get(root);
        if (policy == null) {
            if (API.GetDriveTypeW(new WString(root.toString())) != 3) throw new Failure("OUTSIDE_ROOT");
            policy = new PathPolicy(root);
            volumes.put(root,policy);
        }
        return policy;
    }
    private Path permitted(Path path) throws IOException {
        for (Path blocked : excluded) if (path.startsWith(blocked)) throw new Failure("OUTSIDE_ROOT");
        return path;
    }
    @Override public Path resolve(String key) throws IOException {
        if (key==null || !key.matches("[a-zA-Z]:/.*") || key.contains("\\") || key.contains("//"))
            throw new Failure("OUTSIDE_ROOT");
        try {
            Path path = Path.of(key);
            var guard = volume(path);
            Path result = guard.resolve(key.substring(3));
            return permitted(result.toRealPath());
        } catch (InvalidPathException e) { throw new Failure("OUTSIDE_ROOT"); }
    }
    @Override public String relative(Path path) throws IOException {
        var guard = volume(path);
        String suffix = guard.relative(path);
        Path canonical = permitted(guard.root().resolve(suffix));
        return canonical.toString().replace('\\','/');
    }
}
