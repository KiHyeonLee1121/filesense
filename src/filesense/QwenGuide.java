package filesense;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

final class QwenGuide implements AutoCloseable {
    private final QwenTokenizer tokenizer;
    private final OrtEnvironment env;
    private final OrtSession session;
    private final Map<String, FileGuide.Topic> cache;
    private final Map<String, Integer> tipCache;
    private long nanos;
    private int passes, hits;

    record Usage(long nanos, int passes, int hits) {}
    synchronized void resetUsage() { nanos = 0; passes = 0; hits = 0; }
    synchronized Usage usage() { return new Usage(nanos, passes, hits); }

    QwenGuide(Path folder) throws IOException, OrtException {
        this(folder, InferencePlan.automatic());
    }

    QwenGuide(Path folder, InferencePlan plan) throws IOException, OrtException {
        this(folder, plan, () -> {});
    }

    QwenGuide(Path folder, InferencePlan plan, Runnable verified) throws IOException, OrtException {
        cache = plan.cache();
        tipCache = plan.cache();
        contexts = plan.cache();
        Path model = folder.resolve("topics.onnx");
        Path tokens = folder.resolve("bpe.bin");
        verify(tokens, "5ba57e0fb7109ab0d50565b4bd2bd1db2311f33228c4fd1a7cc4b4c2fcfcfb0a");
        verify(model, "b84466960bb73600252889e7e41a180071d1e289889335cd1cc4dd565d0ffd43");
        verified.run();
        tokenizer = new QwenTokenizer(tokens);
        env = OrtEnvironment.getEnvironment();
        try (var opts = new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(plan.threads());
            if (plan.mode() == Domain.Performance.ECO) opts.addConfigEntry("session.intra_op.allow_spinning", "0");
            opts.setInterOpNumThreads(1);
            session = env.createSession(model.toString(), opts);
        }
    }

    private static void verify(Path path, String expected) throws IOException {
        PathPolicy.checkChain(path);
        var hash = Fingerprint.digest();
        try (var in = new java.security.DigestInputStream(Files.newInputStream(path), hash)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        if (!HexFormat.of().formatHex(hash.digest()).equals(expected)) throw new IOException("QWEN_CHECKSUM");
    }

    static boolean meaningful(String name) {
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        return stem.length() <= 100 && stem.matches("[\\p{L}\\p{N} _().-]+")
            && stem.matches(".*\\p{L}{2,}.*") && !stem.matches("(?i)[a-f0-9_-]{8,}")
            && !stem.matches("(?i)(file|data|temp|img|dsc|unknown|sample|example)[ _-]*[0-9]*");
    }

    synchronized FileGuide.Topic predict(String name, String family) throws OrtException {
        var choices = FileGuide.options(family);
        if (!meaningful(name) || choices.size() < 2) return FileGuide.OTHER;
        String key = family + "/" + name;
        if (cache.containsKey(key)) { hits++; return cache.get(key); }
        long[] ids = tokenizer.chat(FileGuide.prompt(name, choices));
        if (ids.length > 256) return FileGuide.OTHER;
        float[] scores = infer(ids);
        double best = Double.NEGATIVE_INFINITY, second = best;
        int index = 0;
        for (int i = 0; i < choices.size(); i++) {
            if (!Float.isFinite(scores[i])) return FileGuide.OTHER;
            if (scores[i] > best) {
                second = best;
                best = scores[i];
                index = i;
            } else second = Math.max(second, scores[i]);
        }
        var topic = best - second >= 1.5 && FileGuide.supported(choices.get(index), name) ? choices.get(index) : FileGuide.OTHER;
        cache.put(key, topic);
        return topic;
    }

    synchronized int chooseCheck(String name, String family, FileGuide.Topic topic,
                                 List<PurposeGuide.Check> choices) throws OrtException {
        if (choices.isEmpty() || !meaningful(name)) return -1;
        String prompt = PurposeGuide.prompt(name, family, topic, choices);
        if (tipCache.containsKey(prompt)) { hits++; return tipCache.get(prompt); }
        long[] ids = tokenizer.chat(prompt);
        if (ids.length > 320) return -1;
        float[] scores = infer(ids);
        int index = 0;
        for (int i = 0; i < choices.size(); i++) {
            if (!Float.isFinite(scores[i])) return -1;
            if (scores[i] > scores[index]) index = i;
        }
        tipCache.put(prompt, index);
        return index;
    }

    // Only a verified, fixed vocabulary reaches this prompt. The model chooses
    // an interpretation, never a category or permission to modify a file.
    private final Map<String,Boolean> contexts;
    synchronized boolean supportsContext(FileContext context) throws OrtException {
        int expected=switch (context.kind()) {
            case "graphics","game" -> 0;
            case "configuration","library","log" -> 1;
            case "project","code" -> 2;
            case "design" -> 3;
            case "temporary" -> 4;
            default -> -1;
        };
        if (expected<0) return false;
        String prompt="What does the phrase \""+context.clues()+"\" most likely mean? Pick the closest meaning.\n"
            +"A. video game\nB. desktop application\nC. software project\nD. photos, music or video\nE. temporary cache\nF. other\nAnswer with the letter only.";
        String key=expected+"/"+prompt;
        if (contexts.containsKey(key)) { hits++; return contexts.get(key); }
        float[] scores=infer(tokenizer.chat(prompt));
        boolean accepted=true;
        for (int i=0;i<6;i++)
            if (i!=expected && !(scores[expected]-scores[i]>=.5f)) accepted=false;
        contexts.put(key,accepted);
        return accepted;
    }

    private final Map<String,Optional<Translation>> descriptions = new HashMap<>();
    record Translation(String english, String korean) {}
    private static final Map<String,Translation> MEMORY = loadMemory();
    private static Map<String,Translation> loadMemory() {
        Map<String,Translation> map = new HashMap<>();
        try (var lines = new BufferedReader(new InputStreamReader(
                QwenGuide.class.getResourceAsStream("/filesense/translations.tsv"),java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = lines.readLine()) != null;) {
                String[] v = line.split("\t");
                map.put(v[0],new Translation(v[1],v[2]));
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
        return Map.copyOf(map);
    }

    // Generate greedily, but never publish an unreviewed completion. Stop as soon as
    // the token stream diverges from the translation memory for this extension.
    synchronized Translation describe(String ext) throws OrtException {
        var pair = MEMORY.get(ext);
        if (pair == null) return null;
        if (descriptions.containsKey(ext)) { hits++; return descriptions.get(ext).orElse(null); }
        long[] ids = tokenizer.chat("Explain what a ."+ext+" file is used for to a beginner in one short sentence in plain English. No markdown.");
        var sentence = tokenizer.encode(pair.english());
        int length = 0;
        OrtSession.Result previous = null;
        try {
            for (int i=0; i<=sentence.size(); i++) {
                if (Thread.currentThread().isInterrupted()) return null;
                length += ids.length;
                var next = step(ids,length,previous);
                if (previous != null) previous.close();
                previous = next;
                float[] scores = ((float[][][])next.get(0).getValue())[0][0];
                int token = 0;
                for (int k=1;k<scores.length;k++) if (scores[k]>scores[token]) token=k;
                if (i==sentence.size() && (token==151645 || token==151643)) {
                    descriptions.put(ext,Optional.of(pair));
                    return pair;
                }
                if (i==sentence.size() || token!=sentence.get(i)) break;
                ids = new long[]{token};
            }
            descriptions.put(ext,Optional.empty());
            return null;
        } finally { if (previous != null) previous.close(); }
    }

    private float[] infer(long[] ids) throws OrtException {
        try (var out = step(ids,ids.length,null)) {
            return Arrays.copyOfRange(((float[][][])out.get(0).getValue())[0][0],32,58);
        }
    }
    private OrtSession.Result step(long[] ids, int length, OrtSession.Result previous) throws OrtException {
        long[] mask = new long[length];
        Arrays.fill(mask,1);
        try (var input = OnnxTensor.createTensor(env,new long[][]{ids});
             var attention = OnnxTensor.createTensor(env,new long[][]{mask});
             var empty = previous == null ? OnnxTensor.createTensor(env,java.nio.FloatBuffer.allocate(0),new long[]{1,8,0,128}) : null) {
            Map<String,OnnxTensor> args = new HashMap<>();
            args.put("input_ids",input);
            args.put("attention_mask",attention);
            for (int i=0;i<56;i++) {
                args.put("past_key_values."+(i/2)+(i%2==0 ? ".key" : ".value"),
                    previous==null ? empty : (OnnxTensor)previous.get(i+1));
            }
            long start = System.nanoTime();
            var out = session.run(args);
            nanos += System.nanoTime()-start;
            passes++;
            return out;
        }
    }

    @Override public synchronized void close() {
        try { session.close(); } catch (OrtException e) { System.err.println("QWEN_CLOSE_FAILED"); }
    }
}
