package filesense;

import com.sun.jna.Native;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;

public final class PathPolicy {
    private final Path root;
    private final Path realRoot;
    private final Object rootKey;
    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    private interface Kernel32 extends StdCallLibrary { int GetFileAttributesW(WString path); }
    private static final class NativeAccess { static final Kernel32 API = Native.load("kernel32", Kernel32.class); }

    public PathPolicy(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        checkChain(this.root);
        this.realRoot = this.root.toRealPath();
        this.rootKey = Files.readAttributes(this.root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).fileKey();
    }
    public Path root() { return root; }
    public Path resolve(String relative) throws IOException {
        if (relative == null || relative.indexOf('\0') >= 0 || relative.contains("\\") || relative.contains(":")) throw new Failure("OUTSIDE_ROOT");
        Path rel;
        try { rel = Path.of(relative); } catch (InvalidPathException e) { throw new Failure("OUTSIDE_ROOT"); }
        if (rel.isAbsolute()) throw new Failure("OUTSIDE_ROOT");
        for (Path part : rel) {
            String value = part.toString();
            if (value.equals("..") || value.equals(".") || value.endsWith(".") || value.endsWith(" ")) throw new Failure("OUTSIDE_ROOT");
        }
        Path target = root.resolve(rel).normalize();
        if (!target.startsWith(root)) throw new Failure("OUTSIDE_ROOT");
        checkChain(target);
        if (!root.toRealPath().equals(realRoot)) throw new Failure("ROOT_CHANGED");
        Object currentKey = Files.readAttributes(root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).fileKey();
        if (rootKey != null && !rootKey.equals(currentKey)) throw new Failure("ROOT_CHANGED");
        if (!target.toRealPath().startsWith(realRoot)) throw new Failure("OUTSIDE_ROOT");
        return target;
    }
    public String relative(Path target) throws IOException {
        Path absolute = target.toAbsolutePath().normalize();
        if (!absolute.startsWith(root)) throw new Failure("OUTSIDE_ROOT");
        checkChain(absolute);
        Path canonical = absolute.toRealPath();
        if (!canonical.startsWith(realRoot)) throw new Failure("OUTSIDE_ROOT");
        String result = realRoot.relativize(canonical).toString().replace('\\', '/');
        resolve(result);
        return result;
    }
    public static void checkChain(Path target) throws IOException {
        Path absolute = target.toAbsolutePath().normalize();
        Path current = absolute.getRoot();
        inspect(current);
        for (Path part : absolute) { current = current.resolve(part); inspect(current); }
    }
    private static void inspect(Path path) throws IOException {
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (a.isSymbolicLink() || a.isOther()) throw new Failure("LINK_BLOCKED");
        if (WINDOWS) {
            try {
                int flags = NativeAccess.API.GetFileAttributesW(new WString(path.toString()));
                if (flags == -1) throw new Failure("PATH_UNVERIFIED");
                if ((flags & 0x400) != 0) throw new Failure("LINK_BLOCKED");
            } catch (LinkageError | RuntimeException e) { throw new Failure("PATH_UNVERIFIED"); }
        }
    }
}
