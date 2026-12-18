package filesense;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static filesense.Domain.*;

public final class StateStore {
    private final Path directory;
    private final Path file;
    public StateStore(Path base) throws IOException {
        directory = base.resolve("state");
        Files.createDirectories(directory);
        PathPolicy.checkChain(directory);
        file = directory.resolve("state.dat");
    }
    public State load() throws IOException {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.exists(directory.resolve("state.bak"), LinkOption.NOFOLLOW_LINKS) || Files.exists(directory.resolve("initialized"), LinkOption.NOFOLLOW_LINKS)) throw new Failure("STATE_CORRUPT");
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(directory, "state-*.tmp")) { if (stream.iterator().hasNext()) throw new Failure("STATE_CORRUPT"); }
            return State.empty();
        }
        PathPolicy.checkChain(file);
        if (Files.size(file) > 20_000_000) throw new Failure("STATE_CORRUPT");
        try {
            String all = Files.readString(file, StandardCharsets.UTF_8);
            int newline = all.indexOf('\n');
            if (newline != 64) throw new Failure("STATE_CORRUPT");
            String payload = all.substring(newline + 1);
            if (!hash(payload).equals(all.substring(0, newline))) throw new Failure("STATE_CORRUPT");
            Properties p = new Properties(); p.load(new StringReader(payload));
            if (!"1".equals(p.getProperty("version"))) throw new Failure("STATE_CORRUPT");
            Map<String, Entry> entries = new LinkedHashMap<>();
            int count = count(p, "entries", 100000);
            for (int i = 0; i < count; i++) {
                String prefix = "e." + i + ".";
                String path = required(p, prefix + "path");
                Category category = Category.valueOf(required(p, prefix + "category"));
                Operation operation = Operation.valueOf(required(p, prefix + "operation"));
                Fingerprint fp = null;
                if (p.containsKey(prefix + "size")) fp = new Fingerprint(Long.parseLong(required(p, prefix + "size")), required(p, prefix + "modified"),
                    required(p, prefix + "created"), required(p, prefix + "key"), required(p, prefix + "hash"));
                if ((category == Category.DELETE || category == Category.NEEDED) && fp == null) throw new Failure("STATE_CORRUPT");
                if ((category == Category.NEEDED) != (operation == Operation.PROTECTED)) throw new Failure("STATE_CORRUPT");
                if (entries.keySet().stream().anyMatch(key -> key.equalsIgnoreCase(path))) throw new Failure("STATE_CORRUPT");
                entries.put(path, new Entry(category, operation, fp, p.getProperty(prefix + "error", "")));
            }
            List<History> history = new ArrayList<>();
            for (int i = 0, n = count(p, "history", 10000); i < n; i++) {
                String prefix = "h." + i + ".";
                history.add(new History(required(p, prefix + "time"), required(p, prefix + "path"), required(p, prefix + "action"), required(p, prefix + "result"), Long.parseLong(required(p, prefix + "bytes"))));
            }
            Set<String> purposes = new HashSet<>(Arrays.asList(p.getProperty("purposes", "documents").split(",")));
            return new State(entries, history, new Settings(purposes, required(p, "preference"), Boolean.parseBoolean(required(p, "configured")),
                Performance.valueOf(p.getProperty("performance", "AUTO"))));
        } catch (RuntimeException e) { throw new Failure("STATE_CORRUPT"); }
    }
    public void save(State state) throws IOException {
        PathPolicy.checkChain(directory);
        Path marker = directory.resolve("initialized");
        if (Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) PathPolicy.checkChain(marker);
        else {
            try (FileChannel channel = FileChannel.open(marker, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                channel.write(ByteBuffer.wrap("FileSense state v1\n".getBytes(StandardCharsets.UTF_8))); channel.force(true);
            }
        }
        Properties p = new Properties(); p.setProperty("version", "1");
        p.setProperty("configured", String.valueOf(state.settings().configured()));
        p.setProperty("purposes", String.join(",", new TreeSet<>(state.settings().purposes())));
        p.setProperty("performance", state.settings().performance().name());
        p.setProperty("preference", state.settings().preference());
        p.setProperty("entries", String.valueOf(state.entries().size()));
        int i = 0;
        for (var row : new TreeMap<>(state.entries()).entrySet()) {
            String prefix = "e." + i++ + "."; Entry entry = row.getValue();
            p.setProperty(prefix + "path", row.getKey()); p.setProperty(prefix + "category", entry.category().name());
            p.setProperty(prefix + "operation", entry.operation().name()); p.setProperty(prefix + "error", entry.error());
            Fingerprint f = entry.fingerprint();
            if (f != null) {
                p.setProperty(prefix + "size", String.valueOf(f.size())); p.setProperty(prefix + "modified", f.modified());
                p.setProperty(prefix + "created", f.created()); p.setProperty(prefix + "key", f.key()); p.setProperty(prefix + "hash", f.sha256());
            }
        }
        p.setProperty("history", String.valueOf(state.history().size())); i = 0;
        for (History h : state.history()) {
            String prefix = "h." + i++ + ".";
            p.setProperty(prefix + "time", h.time()); p.setProperty(prefix + "path", h.path()); p.setProperty(prefix + "action", h.action());
            p.setProperty(prefix + "result", h.result()); p.setProperty(prefix + "bytes", String.valueOf(h.bytes()));
        }
        StringWriter writer = new StringWriter(); p.store(writer, "FileSense state v1");
        String payload = writer.toString(); byte[] bytes = (hash(payload) + "\n" + payload).getBytes(StandardCharsets.UTF_8);
        Path temp = directory.resolve("state-" + UUID.randomUUID() + ".tmp");
        try {
            try (FileChannel c = FileChannel.open(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes); while (buffer.hasRemaining()) c.write(buffer); c.force(true);
            }
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                PathPolicy.checkChain(file);
                Path backup = directory.resolve("state.bak");
                if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) PathPolicy.checkChain(backup);
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
    private static int count(Properties p, String key, int max) throws IOException { int n = Integer.parseInt(required(p, key)); if (n < 0 || n > max) throw new Failure("STATE_CORRUPT"); return n; }
    private static String required(Properties p, String key) throws IOException { String v = p.getProperty(key); if (v == null) throw new Failure("STATE_CORRUPT"); return v; }
    private static String hash(String data) { return HexFormat.of().formatHex(Fingerprint.digest().digest(data.getBytes(StandardCharsets.UTF_8))); }
}
