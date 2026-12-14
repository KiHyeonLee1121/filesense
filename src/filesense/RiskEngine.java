package filesense;

import java.util.*;
import static filesense.Domain.*;
import static filesense.Messages.text;

public final class RiskEngine {
    public record Assessment(Guidance guidance, String type, String use, String folder, String impact, String evidence) {}
    private final Dictionary dictionary;
    public RiskEngine(Dictionary dictionary) { this.dictionary = dictionary; }
    public Assessment assess(FileItem item, Settings settings) {
        if (item.directory()) return new Assessment(Guidance.CAUTION, text("type.folder"), text("rule.folder.use"), text("rule.folder.role"), text("rule.folder.impact"), text("rule.folder.evidence"));
        String extension = Dictionary.extension(item.name());
        Optional<Dictionary.Definition> definition = dictionary.byExtension(extension);
        String path = "/" + item.path().toLowerCase(Locale.ROOT);
        boolean cache = path.contains("/cache/") || path.contains("/temp/");
        boolean development = path.contains("/src/") || path.contains("/build/") || path.contains("/libraries/") || Set.of("java", "class", "jar", "dll", "py", "js").contains(extension);
        Guidance guidance = definition.isPresent() ? Guidance.CAUTION : Guidance.UNKNOWN;
        String evidence = definition.map(Dictionary.Definition::evidence).orElse(text("rule.unknown.evidence"));
        if (cache && Set.of("tmp", "cache").contains(extension)) { guidance = Guidance.CANDIDATE; evidence += "\n" + text("rule.cache.evidence"); }
        if (settings.purposes().contains("development") && development) { guidance = Guidance.CAUTION; evidence += "\n" + text("rule.development"); }
        if (item.entry().category() == Category.NEEDED) { guidance = Guidance.CAUTION; evidence += "\n" + text("rule.protected"); }
        if (guidance == Guidance.UNKNOWN && settings.preference().equals("uncertain")) evidence += "\n" + text("rule.hold");
        return new Assessment(guidance, definition.map(Dictionary.Definition::title).orElse(text("rule.unknown.type")),
            definition.map(Dictionary.Definition::use).orElse(text("rule.unknown.use")), cache ? text("rule.cache.role") : development ? text("rule.development.role") : text("rule.general.role"),
            definition.map(Dictionary.Definition::impact).orElse(text("rule.unknown.impact")), evidence);
    }
}
