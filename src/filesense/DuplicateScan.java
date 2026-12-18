package filesense;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntConsumer;
import static filesense.Domain.*;

final class DuplicateScan {
    record Copy(FileItem file, Fingerprint fingerprint) {}
    record Group(List<Copy> copies) {
        Group { copies = List.copyOf(copies); }
        long bytes() { return copies.get(0).file.size(); }
        long redundant() { return bytes() * (copies.size() - 1L); }
    }
    record Result(List<Group> groups, int scanned, int skipped, int aliases) {
        Result { groups = List.copyOf(groups); }
        long redundant() { return groups.stream().mapToLong(Group::redundant).sum(); }
    }

    private static final Comparator<Copy> ORDER = Comparator
        .comparingInt((Copy c) -> switch (c.file.entry().category()) {
            case NEEDED -> 0;
            case DELETE -> 2;
            default -> 1;
        }).thenComparingLong(c -> c.file.modified()).thenComparing(c -> c.file.path());

    private final FileService files;
    private final String scope;
    DuplicateScan(FileService files) { this(files,files.initialFolder()); }
    DuplicateScan(FileService files,String scope) { this.files = files; this.scope = scope; }

    private static void checkpoint() throws Failure {
        if (Thread.currentThread().isInterrupted()) throw new Failure("CANCELLED");
    }

    Result run(IntConsumer progress) throws IOException {
        Map<Long, List<FileItem>> sizes = new LinkedHashMap<>();
        ArrayDeque<String> folders = new ArrayDeque<>();
        folders.add(scope);
        int seen = 0, skipped = 0, aliases = 0;
        while (!folders.isEmpty()) {
            checkpoint();
            String folder = folders.removeFirst();
            List<FileItem> items;
            try { items = files.list(folder); }
            catch (IOException | DirectoryIteratorException e) {
                checkpoint();
                if (folder.equals(scope)) throw e;
                skipped++;
                continue;
            }
            for (FileItem file : items) {
                checkpoint();
                if (file.directory()) { folders.addLast(file.path()); continue; }
                if (file.size() == 0 || !file.entry().error().isEmpty()) { skipped++; continue; }
                sizes.computeIfAbsent(file.size(), k -> new ArrayList<>()).add(file);
                if (++seen % 32 == 0) progress.accept(seen);
            }
        }
        progress.accept(seen);
        List<Group> groups = new ArrayList<>();
        for (var bucket : sizes.values()) {
            checkpoint();
            if (bucket.size() < 2) continue;
            Map<String, List<Copy>> hashes = new LinkedHashMap<>();
            for (FileItem item : bucket) {
                checkpoint();
                try {
                    Fingerprint fp = Fingerprint.capture(files.policy(), item.path());
                    if (fp.size() != item.size() || java.time.Instant.parse(fp.modified()).toEpochMilli() != item.modified()) {
                        skipped++;
                        continue;
                    }
                    hashes.computeIfAbsent(fp.sha256(), k -> new ArrayList<>()).add(new Copy(item, fp));
                } catch (IOException e) { checkpoint(); skipped++; }
            }
            for (var matches : hashes.values()) {
                if (matches.size() < 2) continue;
                matches.sort(ORDER);
                List<Copy> confirmed = new ArrayList<>();
                for (Copy candidate : matches) {
                    checkpoint();
                    try {
                        Path path = files.policy().resolve(candidate.file.path());
                        if (!confirmed.isEmpty()) {
                            if (sameFile(path, confirmed)) { aliases++; continue; }
                            Path first = files.policy().resolve(confirmed.get(0).file.path());
                            if (!equalBytes(first, path)) { skipped++; continue; }
                        }
                        if (!current(candidate)) { skipped++; continue; }
                        confirmed.add(candidate);
                    } catch (IOException e) { checkpoint(); skipped++; }
                }
                if (confirmed.size() > 1) {
                    try {
                        if (current(confirmed.get(0))) groups.add(new Group(confirmed));
                        else skipped += confirmed.size();
                    } catch (IOException e) { checkpoint(); skipped += confirmed.size(); }
                }
            }
        }
        groups.sort(Comparator.comparingLong(Group::redundant).reversed());
        return new Result(groups, seen, skipped, aliases);
    }

    boolean current(Copy copy) throws IOException {
        return Fingerprint.capture(files.policy(), copy.file.path()).equals(copy.fingerprint);
    }

    private boolean sameFile(Path candidate, List<Copy> known) throws IOException {
        for (Copy other : known) {
            checkpoint();
            if (Files.isSameFile(candidate, files.policy().resolve(other.file.path()))) return true;
        }
        return false;
    }

    private static boolean equalBytes(Path first, Path next) throws IOException {
        try (var a = Files.newInputStream(first, LinkOption.NOFOLLOW_LINKS);
             var b = Files.newInputStream(next, LinkOption.NOFOLLOW_LINKS)) {
            byte[] x = new byte[65536], y = new byte[x.length];
            while (true) {
                checkpoint();
                int n = a.readNBytes(x, 0, x.length);
                if (n != b.readNBytes(y, 0, y.length) || !Arrays.equals(x, 0, n, y, 0, n)) return false;
                if (n == 0) return true;
            }
        }
    }
}
