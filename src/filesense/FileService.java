package filesense;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import static filesense.Domain.*;

public final class FileService {
    private final PathPolicy policy;
    private final StateStore store;
    private volatile State state;
    private record Change(String path, Entry before, Entry after) {}
    private volatile List<Change> last = List.of();
    boolean canUndo() { return !last.isEmpty() && !readOnly; }
    boolean undoNeedsConfirmation() {
        return last.stream().anyMatch(c -> c.after.category()==Category.NEEDED || c.before.category()==Category.DELETE);
    }
    // Restore a whole gesture in a single state write. Never undo a trash operation.
    synchronized int undo() throws IOException {
        ensureWritable();
        List<Change> batch = last;
        if (batch.isEmpty()) throw new Failure("NO_UNDO");
        Map<String,Entry> entries = new HashMap<>(state.entries());
        List<History> history = new ArrayList<>(state.history());
        for (Change c : batch) {
            if (entry(c.path) != c.after) throw new Failure("CHANGED");
            Fingerprint current = Fingerprint.capture(policy,c.path);
            if (!current.equals(c.after.fingerprint()) ||
                    c.before.category()!=Category.NONE && !current.equals(c.before.fingerprint()))
                throw new Failure("CHANGED");
            Entry prior = c.before;
            entries.remove(findKey(entries,c.path));
            if (prior.category()!=Category.NONE)
                entries.put(c.path,new Entry(prior.category(),prior.operation(),prior.fingerprint(),prior.error()));
            history.add(new History(Instant.now().toString(),c.path,"UNDO","OK",0));
        }
        commit(new State(entries,history.subList(Math.max(0,history.size()-10000),history.size()),state.settings()));
        last = List.of();
        return batch.size();
    }
    private volatile boolean readOnly;
    private volatile String warning = "";
    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
    public FileService(Path dataDirectory) throws IOException {
        this(dataDirectory, new PathPolicy(dataDirectory.resolve("workspace")));
    }
    static FileService desktop(Path project) throws IOException {
        return new FileService(project.resolve("data/local"),
            new LocalPaths(project,Path.of(System.getProperty("user.home"))));
    }
    String initialFolder() { return policy instanceof LocalPaths local ? local.start() : ""; }
    FileService(Path dataDirectory, PathPolicy policy) throws IOException {
        this.policy = policy;
        store = new StateStore(dataDirectory);
        try { state = store.load(); }
        catch (IOException e) { state = State.empty(); readOnly = true; warning = "STATE_CORRUPT"; }
    }
    public PathPolicy policy() { return policy; }
    public boolean readOnly() { return readOnly; }
    public String warning() { return warning; }
    public Entry entry(String path) {
        Map<String, Entry> snapshot = state.entries();
        return snapshot.getOrDefault(findKey(snapshot, path), Entry.empty());
    }
    public Map<String, Entry> entries() { return state.entries(); }
    public List<History> history() { return state.history(); }
    public Settings settings() { return state.settings(); }
    public List<String> queued() { return state.entries().entrySet().stream().filter(e -> e.getValue().category() == Category.DELETE && e.getValue().operation() != Operation.COMPLETED).map(Map.Entry::getKey).sorted().toList(); }
    private static String findKey(Map<String, Entry> entries, String path) {
        if (WINDOWS) return entries.keySet().stream().filter(key -> key.equalsIgnoreCase(path)).findFirst().orElse(path);
        return path;
    }
    public List<FileItem> list(String directory) throws IOException {
        Path folder = policy.resolve(directory);
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new Failure("NOT_DIRECTORY");
        List<FileItem> items = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path path : stream) {
                if (Thread.currentThread().isInterrupted()) throw new Failure("CANCELLED");
                try {
                    if (policy instanceof LocalPaths) {
                        var dos = Files.readAttributes(path,java.nio.file.attribute.DosFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
                        if (dos.isHidden() || dos.isSystem() || dos.isOther() || dos.isSymbolicLink()) continue;
                    }
                    String relative = policy.relative(path);
                    BasicFileAttributes a = Files.readAttributes(policy.resolve(relative), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    items.add(new FileItem(relative, path.getFileName().toString(), a.isDirectory(), a.isDirectory() ? 0 : a.size(), a.lastModifiedTime().toMillis(), entry(relative)));
                } catch (IOException e) {
                    if (policy instanceof LocalPaths && e instanceof Failure
                            && Set.of("OUTSIDE_ROOT","LINK_BLOCKED").contains(e.getMessage())) continue;
                    String relative = directory.isEmpty() ? path.getFileName().toString() : directory + "/" + path.getFileName();
                    items.add(new FileItem(relative, path.getFileName().toString(), false, 0, 0, new Entry(Category.UNKNOWN, Operation.FAILED, null, Failure.code(e))));
                }
            }
        }
        policy.resolve(directory);
        items.sort(Comparator.comparing(FileItem::directory).reversed().thenComparing(FileItem::name, String.CASE_INSENSITIVE_ORDER));
        return items;
    }
    public synchronized List<Outcome> classify(Collection<String> paths, Category category, boolean confirmedUnprotect) {
        List<Change> changes = new ArrayList<>();
        List<Outcome> outcomes = new ArrayList<>(); Set<String> seen = new HashSet<>();
        for (String supplied : paths) {
            String path = supplied;
            try {
                if (readOnly) throw new Failure(warning);
                path = policy.relative(policy.resolve(supplied));
                if (!seen.add(path.toLowerCase(Locale.ROOT))) throw new Failure("DUPLICATE");
                Entry before = entry(path);
                if (before.category() == Category.NEEDED && category != Category.NEEDED && !confirmedUnprotect) throw new Failure("PROTECTED");
                if (category == Category.DELETE && before.category() == Category.DELETE && before.operation() != Operation.COMPLETED) throw new Failure("DUPLICATE");
                Fingerprint fp = Fingerprint.capture(policy, path);
                Operation operation = category == Category.NEEDED ? Operation.PROTECTED : category == Category.DELETE ? Operation.PENDING : Operation.NORMAL;
                update(path, new Entry(category, operation, fp, ""), "CLASSIFY_" + category, "OK", 0);
                if (before.operation()==Operation.COMPLETED) before = Entry.empty();
                changes.add(new Change(path,before,entry(path)));
                outcomes.add(new Outcome(path, true, "OK", fp.size()));
            } catch (Exception e) { outcomes.add(new Outcome(path, false, Failure.code(e), 0)); }
        }
        if (!changes.isEmpty()) last = List.copyOf(changes);
        return outcomes;
    }
    public synchronized void saveSettings(Settings settings) throws IOException { ensureWritable(); commit(new State(state.entries(), state.history(), settings)); }
    public synchronized List<Outcome> cancelQueue(Collection<String> paths) {
        List<Outcome> result = new ArrayList<>();
        for (String path : new LinkedHashSet<>(paths)) {
            try {
                Entry current = entry(path);
                if (current.category() != Category.DELETE || current.operation() == Operation.COMPLETED) throw new Failure("NOT_QUEUED");
                update(path, Entry.empty(), "CANCEL_QUEUE", "OK", 0);
                result.add(new Outcome(path, true, "OK", 0));
            } catch (Exception e) { result.add(new Outcome(path, false, Failure.code(e), 0)); }
        }
        return result;
    }
    synchronized void update(String path, Entry entry, String action, String result, long bytes) throws IOException {
        ensureWritable();
        Map<String, Entry> entries = new HashMap<>(state.entries()); entries.remove(findKey(entries, path)); entries.put(path, entry);
        List<History> history = new ArrayList<>(state.history());
        history.add(new History(Instant.now().toString(), path, action, result, bytes));
        if (history.size() > 10000) history = new ArrayList<>(history.subList(history.size() - 10000, history.size()));
        commit(new State(entries, history, state.settings()));
        if (!action.startsWith("CLASSIFY_")) last = List.of();
    }
    synchronized void ensureWritable() throws IOException { if (readOnly) throw new Failure(warning); }
    private void commit(State next) throws IOException {
        try { store.save(next); state = next; }
        catch (IOException e) { readOnly = true; warning = "STATE_WRITE_FAILED"; throw new Failure(warning); }
    }
}
