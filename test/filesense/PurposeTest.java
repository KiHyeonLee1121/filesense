package filesense;

import java.nio.file.Path;
import java.util.*;
import static filesense.CoreTest.check;

public final class PurposeTest {
    public static void main(String[] args) throws Exception {
        var school = Domain.Settings.defaults();
        var work = new Domain.Settings(Set.of("work"), "balanced", true);
        var both = new Domain.Settings(Set.of("work", "documents"), "balanced", true);
        check(PurposeGuide.options("spreadsheet", both).size() == 4, "multiple profiles");
        check(PurposeGuide.options("library", school).isEmpty(), "unrelated purpose omitted");
        try (var model = new QwenGuide(Path.of("models/qwen3"))) {
            String name = "budget.csv";
            var topic = model.predict(name, "spreadsheet");
            for (var settings : List.of(school, work, both, school)) {
                var options = PurposeGuide.options("spreadsheet", settings);
                int i = model.chooseCheck(name, "spreadsheet", topic, options);
                check(i >= 0 && i < options.size(), "actual profile inference");
                var selected = options.get(i);
                check(settings.purposes().contains(selected.purpose()), "no cross-profile cache");
                check(!selected.display().contains("tip."), "localized tip");
                System.out.println("PROFILE " + settings.purposes() + " -> " + selected.key());
            }
            check(model.chooseCheck("8f4a9c02.bin", "unknown", FileGuide.OTHER,
                PurposeGuide.options("unknown", new Domain.Settings(Set.of("games"),"balanced",true))) == -1, "opaque");
        }
        System.out.println("PurposeTest PASS");
    }
}
