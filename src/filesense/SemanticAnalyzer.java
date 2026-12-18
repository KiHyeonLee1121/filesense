package filesense;

import java.nio.file.Path;
import java.util.*;

public interface SemanticAnalyzer extends AutoCloseable {
    record Candidate(String id, String title, String explanation, double score) {}
    record Result(List<Candidate> candidates, boolean accepted, double margin, double millis, String status, boolean cached) {
        public Result(List<Candidate> candidates, boolean accepted, double margin, double millis, String status) {
            this(candidates, accepted, margin, millis, status, false);
        }
        public Result { candidates = List.copyOf(candidates); }
        public String display() {
            if (!status.equals("OK")) return Messages.text(status.equals("MODEL_UNAVAILABLE") ? "semantic.missing" : "semantic.insufficient");
            String top = String.join(" / ", candidates.stream().limit(3).map(c -> c.title() + " " + String.format(Locale.ROOT, "%.3f", c.score())).toList());
            if (!accepted) return Messages.text("semantic.insufficient") + "\n" + Messages.text("semantic.top", top);
            Candidate c = candidates.get(0);
            return Messages.text("semantic.candidate", c.title(), c.explanation(), String.format(Locale.ROOT, "%.3f", c.score()), String.format(Locale.ROOT, "%.3f", margin), cached ? Messages.text("perf.cached") : String.format(Locale.ROOT, "%.1f ms", millis)) + "\n" + Messages.text("semantic.top", top);
        }
    }
    Result analyze(String text);
    boolean available();
    @Override default void close() {}
    static SemanticAnalyzer unavailable() { return new SemanticAnalyzer() {
        public Result analyze(String text) { return new Result(List.of(), false, 0, 0, "MODEL_UNAVAILABLE"); }
        public boolean available() { return false; }
    }; }
    static SemanticAnalyzer open(Path models, Dictionary dictionary) {
        return open(models, dictionary, InferencePlan.automatic());
    }
    static SemanticAnalyzer open(Path models, Dictionary dictionary, InferencePlan plan) {
        try { return (SemanticAnalyzer)Class.forName("filesense.OnnxSemanticAnalyzer").getConstructor(Path.class, Dictionary.class, InferencePlan.class).newInstance(models, dictionary, plan); }
        catch (ReflectiveOperationException | LinkageError e) { System.err.println("MODEL_UNAVAILABLE: " + e.getClass().getSimpleName()); return unavailable(); }
    }
}
