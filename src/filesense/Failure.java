package filesense;

import java.io.IOException;

public final class Failure extends IOException {
    private static final long serialVersionUID = 1L;
    public Failure(String code) { super(code); }
    public static String code(Exception e) {
        if (e instanceof Failure) return e.getMessage();
        if (e instanceof java.nio.file.NoSuchFileException) return "MISSING";
        if (e instanceof java.nio.file.AccessDeniedException || e instanceof SecurityException) return "ACCESS_DENIED";
        return "IO_ERROR";
    }
}
