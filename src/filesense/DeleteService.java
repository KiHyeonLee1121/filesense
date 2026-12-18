package filesense;

import java.awt.Desktop;
import java.nio.file.*;
import java.nio.file.attribute.DosFileAttributes;
import java.util.*;
import java.util.function.BooleanSupplier;
import static filesense.Domain.*;

public final class DeleteService {
    @FunctionalInterface public interface Trash { boolean move(Path path) throws Exception; }
    public static final class Approval {
        private final Map<String, Fingerprint> accepted;
        private final List<Outcome> excluded;
        private final Map<String, Entry> entries;
        private final Map<String, FormatCheck> formats;
        FormatCheck format(String path) { return formats.get(path); }
        private Approval(Map<String, Fingerprint> accepted, List<Outcome> excluded, Map<String, Entry> entries, Map<String, FormatCheck> formats) { this.formats = Map.copyOf(formats); this.accepted = Collections.unmodifiableMap(new LinkedHashMap<>(accepted)); this.excluded = List.copyOf(excluded); this.entries = Map.copyOf(entries); }
        public Map<String, Fingerprint> accepted() { return accepted; }
        public List<Outcome> excluded() { return excluded; }
        public long bytes() { return accepted.values().stream().mapToLong(Fingerprint::size).sum(); }
    }
    private final FileService files;
    private final Trash trash;
    private final BooleanSupplier supported;
    private final Set<Approval> issued = Collections.newSetFromMap(new IdentityHashMap<>());
    public DeleteService(FileService files) { this(files, p -> Desktop.getDesktop().moveToTrash(p.toFile()), DeleteService::desktopSupported); }
    public DeleteService(FileService files, Trash trash, BooleanSupplier supported) { this.files = files; this.trash = trash; this.supported = supported; }
    public static boolean desktopSupported() { return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH); }
    public Approval preflight() {
        synchronized (files) {
            Map<String, Fingerprint> accepted = new LinkedHashMap<>(); List<Outcome> excluded = new ArrayList<>();
            Map<String, FormatCheck> formats = new HashMap<>();
            for (String path : files.queued()) {
                try {
                    Fingerprint current = validate(path, files.entry(path).fingerprint());
                    formats.put(path, FormatCheck.inspect(files.policy(), path));
                    accepted.put(path, current);
                }
                catch (Exception e) { excluded.add(new Outcome(path, false, Failure.code(e), 0)); }
            }
            Map<String, Entry> entries = new HashMap<>(); accepted.keySet().forEach(path -> entries.put(path, files.entry(path)));
            Approval approval = new Approval(accepted, excluded, entries, formats); issued.add(approval); return approval;
        }
    }
    public void cancel(Approval approval) { synchronized (files) { issued.remove(approval); } }
    public List<Outcome> execute(Approval approval) {
        synchronized (files) {
            if (!issued.remove(approval)) return List.of();
            List<Outcome> result = new ArrayList<>();
            for (var item : approval.accepted.entrySet()) {
                String path = item.getKey(); Entry before = files.entry(path);
                try {
                    if (before != approval.entries.get(path)) throw new Failure("APPROVAL_EXPIRED");
                    validate(path, item.getValue());
                    files.update(path, before, "TRASH_ATTEMPT", "PENDING", 0);
                    validate(path, item.getValue());
                    boolean moved = trash.move(files.policy().resolve(path));
                    if (!moved) throw new Failure("TRASH_FAILED");
                    files.update(path, new Entry(before.category(), Operation.COMPLETED, before.fingerprint(), ""), "TRASH", "OK", item.getValue().size());
                    result.add(new Outcome(path, true, "OK", item.getValue().size()));
                } catch (Exception e) {
                    String code = Failure.code(e);
                    try {
                        Entry current = files.entry(path);
                        if (current.category() == Category.DELETE) files.update(path, new Entry(current.category(), Operation.FAILED, current.fingerprint(), code), "TRASH", code, 0);
                    } catch (Exception storageFailure) { code = "STATE_WRITE_FAILED"; }
                    result.add(new Outcome(path, false, code, 0));
                }
            }
            return result;
        }
    }
    private Fingerprint validate(String path, Fingerprint expected) throws Exception {
        files.ensureWritable();
        Entry current = files.entry(path);
        if (current.category() == Category.NEEDED) throw new Failure("PROTECTED");
        if (current.category() != Category.DELETE || current.operation() == Operation.COMPLETED) throw new Failure("NOT_QUEUED");
        if (!supported.getAsBoolean()) throw new Failure("TRASH_UNSUPPORTED");
        Path resolved = files.policy().resolve(path);
        if (!Files.isWritable(resolved) || !Files.isWritable(resolved.getParent())) throw new Failure("ACCESS_DENIED");
        if (Files.getFileStore(resolved).supportsFileAttributeView("dos")) {
            DosFileAttributes a = Files.readAttributes(resolved, DosFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (a.isReadOnly() || a.isSystem()) throw new Failure("READ_ONLY");
        }
        Fingerprint actual = Fingerprint.capture(files.policy(), path);
        if (expected == null || !actual.equals(expected) || !actual.equals(current.fingerprint())) throw new Failure("CHANGED");
        return actual;
    }
}
