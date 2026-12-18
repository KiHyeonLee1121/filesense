package filesense;

import ai.onnxruntime.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public final class OnnxSemanticAnalyzer implements SemanticAnalyzer {
    public static final double MIN_SCORE = 0.48;
    public static final double MIN_MARGIN = 0.055;
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final WordPieceTokenizer tokenizer;
    private final List<Dictionary.Definition> definitions;
    private final List<float[]> vectors = new ArrayList<>();
    private final Map<String, Result> cache;
    private volatile boolean available = true;
    private double lastMillis;
    public OnnxSemanticAnalyzer(Path models, Dictionary dictionary) throws IOException, OrtException {
        this(models, dictionary, InferencePlan.automatic());
    }
    public OnnxSemanticAnalyzer(Path models, Dictionary dictionary, InferencePlan plan) throws IOException, OrtException {
        cache = plan.cache();
        Path model = models.resolve("model_quantized.onnx"); PathPolicy.checkChain(model); PathPolicy.checkChain(models.resolve("vocab.txt"));
        tokenizer = new WordPieceTokenizer(models.resolve("vocab.txt")); definitions = dictionary.definitions(); environment = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            if (plan.mode() == Domain.Performance.ECO) options.addConfigEntry("session.intra_op.allow_spinning", "0");
            options.setIntraOpNumThreads(plan.miniThreads()); options.setInterOpNumThreads(1); options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            session = environment.createSession(model.toString(), options);
        }
        try {
            if (!session.getInputNames().equals(Set.of("input_ids", "attention_mask", "token_type_ids"))) throw new IOException("MODEL_INPUT_MISMATCH");
            if (!session.getOutputNames().contains("last_hidden_state")) throw new IOException("MODEL_OUTPUT_MISMATCH");
            for (Dictionary.Definition definition : definitions) vectors.add(embed(definition.terms()));
            System.out.println("MODEL_READY inputs=" + session.getInputInfo() + " outputs=" + session.getOutputInfo() + " dictionary=" + dictionary.version());
        } catch (IOException | OrtException | RuntimeException e) { session.close(); throw e; }
    }
    @Override public boolean available() { return available; }
    @Override public synchronized Result analyze(String text) {
        if (!available) return SemanticAnalyzer.unavailable().analyze(text);
        String query = text.strip().toLowerCase(Locale.ROOT);
        if (!meaningful(query)) return new Result(List.of(), false, 0, 0, "INSUFFICIENT");
        Result saved = cache.get(query);
        if (saved != null) return new Result(saved.candidates(), saved.accepted(), saved.margin(), 0, saved.status(), true);
        try {
            float[] input = embed(query); List<Candidate> candidates = new ArrayList<>();
            for (int i = 0; i < vectors.size(); i++) {
                float[] vector = vectors.get(i); double score = 0; for (int j = 0; j < vector.length; j++) score += input[j] * vector[j];
                Dictionary.Definition definition = definitions.get(i); candidates.add(new Candidate(definition.id(), definition.title(), definition.use(), score));
            }
            candidates.sort(Comparator.comparingDouble(Candidate::score).reversed()); double margin = candidates.get(0).score() - candidates.get(1).score();
            Result result = new Result(candidates.subList(0, Math.min(3, candidates.size())), candidates.get(0).score() >= MIN_SCORE && margin >= MIN_MARGIN, margin, lastMillis, "OK");
            cache.put(query, result); return result;
        } catch (OrtException | RuntimeException e) { available = false; System.err.println("MODEL_FAILED: " + e.getClass().getSimpleName()); return SemanticAnalyzer.unavailable().analyze(text); }
    }
    private boolean meaningful(String query) {
        if (query.length() < 3 || query.matches("[0-9a-f -]{8,}") || !query.matches(".*[a-z]{3,}.*")) return false;
        long[] ids = tokenizer.encode(query); long known = Arrays.stream(ids).filter(i -> i != 101 && i != 102 && i != 100).count();
        return known > 0;
    }
    private OrtSession.Result runTimed(Map<String, OnnxTensor> inputs) throws OrtException {
        long start = System.nanoTime();
        var output = session.run(inputs);
        lastMillis = (System.nanoTime() - start) / 1_000_000.0;
        return output;
    }
    private float[] embed(String text) throws OrtException {
        long[] ids = tokenizer.encode(text); long[] mask = new long[ids.length]; Arrays.fill(mask, 1); long[] types = new long[ids.length];
        try (OnnxTensor input = OnnxTensor.createTensor(environment, new long[][]{ids}); OnnxTensor attention = OnnxTensor.createTensor(environment, new long[][]{mask}); OnnxTensor tokenTypes = OnnxTensor.createTensor(environment, new long[][]{types});
             OrtSession.Result output = runTimed(Map.of("input_ids", input, "attention_mask", attention, "token_type_ids", tokenTypes))) {
            float[][][] hidden = (float[][][])output.get("last_hidden_state").orElseThrow().getValue();
            if (hidden.length != 1 || hidden[0].length != ids.length || hidden[0][0].length != 384) throw new IllegalStateException("MODEL_SHAPE_MISMATCH");
            float[] pooled = new float[384]; double count = 0;
            for (int token = 0; token < ids.length; token++) { if (mask[token] == 0) continue; count++; for (int d = 0; d < pooled.length; d++) pooled[d] += hidden[0][token][d]; }
            double squared = 0; for (int d = 0; d < pooled.length; d++) { pooled[d] /= Math.max(1, count); squared += pooled[d] * pooled[d]; }
            double norm = Math.sqrt(squared); if (!Double.isFinite(norm) || norm < 1e-12) throw new IllegalStateException("MODEL_VECTOR_INVALID");
            for (int d = 0; d < pooled.length; d++) pooled[d] /= norm; return pooled;
        }
    }
    @Override public synchronized void close() { try { session.close(); available = false; } catch (OrtException e) { System.err.println("MODEL_CLOSE_FAILED"); } }
}
