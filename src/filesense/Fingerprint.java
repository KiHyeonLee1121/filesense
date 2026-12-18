package filesense;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;

public record Fingerprint(long size, String modified, String created, String key, String sha256) {
    // Selection reads the header only. Classification and trash still hash every byte.
    static Fingerprint attributes(PathPolicy policy, String key) throws IOException {
        var a = Files.readAttributes(policy.resolve(key),BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if (!a.isRegularFile()) throw new Failure("NOT_REGULAR");
        return new Fingerprint(a.size(),a.lastModifiedTime().toString(),a.creationTime().toString(),Objects.toString(a.fileKey(),""),"");
    }
    public static Fingerprint capture(PathPolicy policy, String relative) throws IOException {
        Path path = policy.resolve(relative);
        BasicFileAttributes before = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!before.isRegularFile()) throw new Failure("NOT_REGULAR");
        MessageDigest digest = digest();
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            ByteBuffer buffer = ByteBuffer.allocate(65536);
            while (channel.read(buffer) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new Failure("CANCELLED");
                buffer.flip(); digest.update(buffer); buffer.clear();
            }
        }
        policy.resolve(relative);
        BasicFileAttributes after = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!metadata(before).equals(metadata(after))) throw new Failure("CHANGED");
        return new Fingerprint(after.size(), after.lastModifiedTime().toString(), after.creationTime().toString(),
            Objects.toString(after.fileKey(), ""), HexFormat.of().formatHex(digest.digest()));
    }
    private static String metadata(BasicFileAttributes a) { return a.size() + ":" + a.lastModifiedTime() + ":" + a.creationTime() + ":" + a.fileKey(); }
    public static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
