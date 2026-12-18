package filesense;

import java.util.*;

public final class Domain {
    private Domain() {}
    public enum Category { NONE, DELETE, UNKNOWN, NEEDED }
    public enum Operation { NORMAL, PROTECTED, PENDING, COMPLETED, FAILED }
    public enum Performance { AUTO, ECO, BALANCED, HIGH }
    public enum Guidance { CANDIDATE, CAUTION, UNKNOWN }
    public record Entry(Category category, Operation operation, Fingerprint fingerprint, String error) {
        public static Entry empty() { return new Entry(Category.NONE, Operation.NORMAL, null, ""); }
    }
    public record FileItem(String path, String name, boolean directory, long size, long modified, Entry entry) {}
    public record Outcome(String path, boolean success, String code, long bytes) {}
    public record History(String time, String path, String action, String result, long bytes) {}
    public record Settings(Set<String> purposes, String preference, boolean configured, Performance performance) {
        public Settings { purposes = Set.copyOf(purposes); Objects.requireNonNull(performance); }
        public Settings(Set<String> purposes, String preference, boolean configured) {
            this(purposes, preference, configured, Performance.AUTO);
        }
        public static Settings defaults() { return new Settings(Set.of("documents"), "uncertain", false); }
    }
    public record State(Map<String, Entry> entries, List<History> history, Settings settings) {
        public State { entries = Map.copyOf(entries); history = List.copyOf(history); }
        public static State empty() { return new State(Map.of(), List.of(), Settings.defaults()); }
    }
}
