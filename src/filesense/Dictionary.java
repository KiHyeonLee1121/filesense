package filesense;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class Dictionary {
    public record Definition(String id, String terms, String title, String use, String impact, String evidence, Set<String> extensions) {}
    private final List<Definition> definitions = new ArrayList<>();
    public Dictionary() throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/filesense/dictionary.tsv")), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] v = line.split("\t", -1);
                if (v.length != 7) throw new IOException("DICTIONARY_INVALID");
                definitions.add(new Definition(v[0], v[1], v[2], v[3], v[4], v[5], Set.copyOf(Arrays.asList(v[6].split(",")))));
            }
        }
    }
    public List<Definition> definitions() { return List.copyOf(definitions); }
    public Optional<Definition> byExtension(String extension) { return definitions.stream().filter(d -> !extension.isBlank() && d.extensions().contains(extension)).findFirst(); }
    public String version() { return "2026-12-17.2"; }
    public static String extension(String name) { int dot = name.lastIndexOf('.'); return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT); }
    public static String query(String path) {
        String text = path.replaceAll("(?<=[a-z])(?=[A-Z])", " ").replaceAll("\\.[^. /]+$", "").replaceAll("[^\\p{L}]+", " ").strip().toLowerCase(Locale.ROOT);
        return text.length() > 512 ? text.substring(text.length() - 512) : text;
    }
}
