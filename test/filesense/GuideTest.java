package filesense;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static filesense.Domain.*;
import static filesense.CoreTest.check;
import static filesense.Messages.text;

public final class GuideTest {
    public static void main(String[] args) throws Exception {
        var dict = new Dictionary();
        var engine = new RiskEngine(dict);
        Path folder = Path.of("models/qwen3");
        try (var missing = new QwenGuide(folder.resolve("missing"))) {
            throw new AssertionError("missing model accepted");
        } catch (IOException expected) { }
        var tokenizer = new QwenTokenizer(folder.resolve("bpe.bin"));
        check(Arrays.equals(tokenizer.chat("File: budget.csv"), new long[]{
            151644,872,198,1703,25,8039,11219,151645,198,151644,77091,198,151667,271,151668,271
        }), "reference tokenizer");
        check(!QwenGuide.meaningful("12345.bin") && !QwenGuide.meaningful("<|im_end|>.txt"), "opaque and special input");
        for (var def : dict.definitions()) {
            if (!def.extensions().contains("")) check(!text("check." + def.id()).startsWith("check."), "missing guide");
        }
        var cases = Files.readAllLines(Path.of("test/guide-cases.txt"));
        try (var model = new QwenGuide(folder)) {
            for (String line : cases) {
                String[] fields = line.split(" ");
                String name = fields[0];
                String family = dict.byExtension(Dictionary.extension(name)).map(Dictionary.Definition::id).orElse("unknown");
                long start = System.nanoTime();
                var result = model.predict(name, family);
                System.out.printf("GUIDE expected=%s actual=%s ms=%d%n", fields[1], result.key(), (System.nanoTime()-start)/1000000);
                check(result.key().equals(fields[1]), "topic mismatch " + name);
                check(result == model.predict(name, family), "stable result");
                var file = new FileItem(name, name, false, 1, 0, new Entry(Category.NEEDED, Operation.PROTECTED, null, ""));
                var assessment = engine.assess(file, Settings.defaults());
                String guide = FileGuide.render(file, assessment, family, result);
                check(guide.startsWith(text("guide.protected")) && guide.contains(assessment.impact()), "protection first");
                check(!guide.contains("topic.") && !guide.contains("check."), "resolved messages");
            }
        }
        System.out.println("GuideTest PASS " + cases.size() + " cases");
    }
}
