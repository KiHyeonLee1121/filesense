package filesense;

import java.nio.file.*;
import java.util.*;

public final class SemanticTest {
    public static void main(String[] args) throws Exception {
        WordPieceTokenizer tokenizer = new WordPieceTokenizer(Path.of("models/vocab.txt"));
        CoreTest.check(Arrays.equals(tokenizer.encode("Hello world!"), new long[]{101, 7592, 2088, 999, 102}), "BERT lowercase special tokens and punctuation");
        CoreTest.check(Arrays.equals(tokenizer.encode("CAFÉ"), new long[]{101, 7668, 102}), "BERT accent normalization");
        CoreTest.check(tokenizer.encode("hello ".repeat(1000)).length == 256, "max sequence length 256");
        CoreTest.check(!SemanticAnalyzer.open(Path.of("models/missing"), new Dictionary()).available(), "missing model fallback");
        Path incompatible = Path.of("data", "test-model-" + UUID.randomUUID()); Files.createDirectories(incompatible);
        Files.copy(Path.of("models/vocab.txt"), incompatible.resolve("vocab.txt")); Files.writeString(incompatible.resolve("model_quantized.onnx"), "not an ONNX model");
        CoreTest.check(!SemanticAnalyzer.open(incompatible, new Dictionary()).available(), "incompatible model fallback");
        try (SemanticAnalyzer model = SemanticAnalyzer.open(Path.of("models"), new Dictionary())) {
            CoreTest.check(model.available(), "real ONNX runtime loaded");
            CoreTest.check(!model.analyze("8f4a9c02").accepted(), "opaque hash held");
            CoreTest.check(!model.analyze("1234").accepted(), "numeric text held");
            for (String query : List.of("dynamic link library", "renderer preferences", "graphics display options", "database records", "purple elephant moon picnic", "data file", "xqzv pprrq")) {
                var result = model.analyze(query);
                String top = result.candidates().isEmpty() ? "none" : result.candidates().get(0).id();
                double score = result.candidates().isEmpty() ? 0 : result.candidates().get(0).score();
                System.out.printf(Locale.ROOT, "SEMANTIC query=%s top=%s score=%.5f margin=%.5f accepted=%s ms=%.2f%n", query, top, score, result.margin(), result.accepted(), result.millis());
                System.out.println("TOP3 " + result.candidates().stream().map(c -> c.id() + "=" + String.format(Locale.ROOT, "%.5f", c.score())).toList());
                if (query.equals("dynamic link library")) CoreTest.check(top.equals("library") && result.accepted(), "library semantic retrieval");
                if (query.equals("renderer preferences")) CoreTest.check(top.equals("rendering") && result.accepted(), "rendering paraphrase retrieval");
                if (query.equals("purple elephant moon picnic") || query.equals("xqzv pprrq") || query.equals("data file")) CoreTest.check(!result.accepted(), "irrelevant or ambiguous terms held");
            }
        }
        System.out.println("SemanticTest PASS actual CPU inference");
    }
}
