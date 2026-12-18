package filesense;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static filesense.Messages.text;

// Header evidence only. Never launch files, expand archives or pass bytes to a model.
record FormatCheck(String kind, Status status, String extension) {
    enum Status { MATCH, CONFLICT, HINT, UNKNOWN, EMPTY }
    private static final Map<String, Set<String>> TYPES = Map.ofEntries(
        Map.entry("PDF", Set.of("pdf")), Map.entry("PNG", Set.of("png")),
        Map.entry("JPEG", Set.of("jpg","jpeg","jpe")), Map.entry("GIF", Set.of("gif")),
        Map.entry("WEBP", Set.of("webp")), Map.entry("WAV", Set.of("wav")),
        Map.entry("ZIP", Set.of("zip","jar","docx","xlsx","pptx","hwpx","odt","ods","odp","apk","docm","xlsm","pptm")),
        Map.entry("OLE", Set.of("doc","xls","ppt","hwp","msi","docx","xlsx","pptx")),
        Map.entry("SQLite", Set.of("sqlite","sqlite3","db","db3")),
        Map.entry("MZ", Set.of("exe","dll","sys","scr","ocx")),
        Map.entry("7Z", Set.of("7z")), Map.entry("RAR", Set.of("rar")),
        Map.entry("GZIP", Set.of("gz","tgz")), Map.entry("FLAC", Set.of("flac")),
        Map.entry("OGG", Set.of("ogg","opus","oga","ogv")),
        Map.entry("UTF8", Set.of("txt","csv","tsv","md","java","py","xml","html","css","js","ini","cfg","json","log","yaml","toml","yml","sql","bat","ps1","cmd"))
    );

    static FormatCheck inspect(PathPolicy policy, String relative) throws IOException {
        Path path = policy.resolve(relative);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new Failure("NOT_REGULAR");
        try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            return classify(path.getFileName().toString(), stream.readNBytes(8192));
        }
    }

    static FormatCheck classify(String name, byte[] bytes) {
        String ext = Dictionary.extension(name);
        if (bytes.length == 0) return new FormatCheck("", Status.EMPTY, ext);
        String kind = detect(bytes);
        boolean known = TYPES.values().stream().anyMatch(set -> set.contains(ext));
        Status state;
        if (kind.isEmpty()) state = Status.UNKNOWN;
        else if (TYPES.get(kind).contains(ext)) state = Status.MATCH;
        else if (known || Set.of("tmp","cache").contains(ext) && !kind.equals("UTF8")) state = Status.CONFLICT;
        else state = Status.HINT;
        return new FormatCheck(kind, state, ext);
    }

    private static String detect(byte[] bytes) {
        String hex = HexFormat.of().formatHex(bytes, 0, Math.min(16, bytes.length));
        if (hex.startsWith("255044462d")) return "PDF";
        if (hex.startsWith("89504e470d0a1a0a")) return "PNG";
        if (hex.startsWith("ffd8ff")) return "JPEG";
        if (hex.startsWith("474946383761") || hex.startsWith("474946383961")) return "GIF";
        if (hex.startsWith("52494646") && hex.length() >= 24) {
            if (hex.startsWith("57454250",16)) return "WEBP";
            if (hex.startsWith("57415645",16)) return "WAV";
        }
        if (hex.startsWith("504b0304") || hex.startsWith("504b0506")) return "ZIP";
        if (hex.startsWith("d0cf11e0a1b11ae1")) return "OLE";
        if (hex.equals("53514c69746520666f726d6174203300")) return "SQLite";
        if (hex.startsWith("4d5a") && bytes.length >= 64) {
            int offset = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(60);
            if (offset >= 64 && offset <= bytes.length - 4 && bytes[offset] == 80 && bytes[offset+1] == 69
                    && bytes[offset+2] == 0 && bytes[offset+3] == 0) return "MZ";
        }
        if (hex.startsWith("377abcaf271c")) return "7Z";
        if (hex.startsWith("526172211a07")) return "RAR";
        if (hex.startsWith("1f8b08")) return "GZIP";
        if (hex.startsWith("664c6143")) return "FLAC";
        if (hex.startsWith("4f676753")) return "OGG";
        for (byte b : bytes) if (b >= 0 && b < 32 && b != 9 && b != 10 && b != 13) return "";
        var decoder = StandardCharsets.UTF_8.newDecoder();
        var chars = CharBuffer.allocate(bytes.length);
        var result = decoder.decode(ByteBuffer.wrap(bytes), chars, bytes.length < 8192);
        if (!result.isError() && chars.position() > 0) return "UTF8";
        return "";
    }

    boolean conflict() { return status == Status.CONFLICT; }

    String display() {
        String label = switch (kind) {
            case "MZ", "OLE", "UTF8", "ZIP" -> text("format." + kind);
            default -> kind;
        };
        return text("format." + status, extension.isEmpty() ? text("format.none") : "." + extension, label);
    }
}
