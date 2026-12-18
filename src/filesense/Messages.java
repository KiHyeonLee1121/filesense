package filesense;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.*;

public final class Messages {
    private static final Properties TEXT = new Properties();
    static {
        try (Reader reader = new InputStreamReader(Objects.requireNonNull(Messages.class.getResourceAsStream("/filesense/ui.properties")), StandardCharsets.UTF_8)) { TEXT.load(reader); }
        catch (IOException e) { throw new ExceptionInInitializerError(e); }
    }
    private Messages() {}
    static String pattern(String key) { return Objects.requireNonNull(TEXT.getProperty(key)); }
    public static String text(String key, Object... args) { return MessageFormat.format(TEXT.getProperty(key, key), args); }
    public static String error(String code) { return text("error." + code) + " [" + code + "]"; }
    public static String bytes(long size) {
        if (size < 1024) return size + " B";
        if (size < 1048576) return String.format(Locale.ROOT, "%.1f KB", size / 1024.0);
        if (size < 1073741824) return String.format(Locale.ROOT, "%.1f MB", size / 1048576.0);
        return String.format(Locale.ROOT, "%.2f GB", size / 1073741824.0);
    }
}
