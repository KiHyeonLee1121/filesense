package filesense;

import java.nio.file.*;
import java.util.*;
import static filesense.CoreTest.check;
import static filesense.Startup.Phase;

public final class StartupTest {
    public static void main(String[] args) throws Exception {
        Path root = Path.of("data","test-startup-" + UUID.randomUUID());
        Path workspace = Files.createDirectories(root.resolve("data/workspace"));
        Files.writeString(workspace.resolve("note.txt"),"startup");
        List<Phase> stages = new ArrayList<>();
        Startup basic = Startup.prepare(root,new FileService(root.resolve("data")),stages::add);
        try (var models = basic.models()) {
            check(models.result() == Phase.BASIC,"without models");
            check(basic.items().size()==1,"listing fallback");
            check(stages.equals(List.of(Phase.PROFILE,Phase.MINILM,Phase.VERIFY,Phase.FILES,Phase.SCREEN)),"missing model stages");
        }
        stages.clear();
        Startup full = Startup.prepare(App.locateProject(),stages::add);
        try (var models = full.models()) {
            check(models.result()==Phase.READY,"both models ready");
            check(new Startup.Models(models.semantic(),null).result()==Phase.LIMITED,"MiniLM only");
            check(new Startup.Models(SemanticAnalyzer.unavailable(),models.qwen()).result()==Phase.LIMITED,"Qwen only");
            check(stages.equals(List.of(Phase.PROFILE,Phase.MINILM,Phase.VERIFY,Phase.QWEN,Phase.FILES,Phase.SCREEN)),"full stages");
            double last = Phase.SYSTEM.fraction;
            for (Phase phase : stages) {
                check(phase.fraction > last && phase.fraction < 1, "forward progress");
                last = phase.fraction;
            }
        }
        for (Phase phase : Phase.values()) {
            String key = "splash." + phase;
            check(!Messages.text(key).equals(key),"missing caption " + key);
        }
        System.out.println("StartupTest PASS phases, loaded models, fallback and captions");
    }
}
