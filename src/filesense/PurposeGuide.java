package filesense;

import java.util.*;
import static filesense.Messages.text;

// Restrict both the profile input and the output to applicable, curated checks.
final class PurposeGuide {
    record Check(String purpose, String families, String question, String key) {
        boolean matches(String family, Domain.Settings settings) {
            return settings.purposes().contains(purpose) && Arrays.asList(families.split(" ")).contains(family);
        }
        String display() { return text("purpose." + purpose) + "  ·  " + text("tip." + key); }
    }

    private static final List<Check> CHECKS = List.of(
        new Check("documents","document spreadsheet backup source photo media","school submission requirements","submit"),
        new Check("documents","document spreadsheet backup source photo media","editable originals and revision history","revision"),
        new Check("work","document spreadsheet database backup photo media log","shared team documents","team"),
        new Check("work","document spreadsheet database backup photo media log","receipts, accounting or audit records","audit"),
        new Check("development","source compiled library configuration database backup temporary log application","source control and local edits","git"),
        new Check("development","source compiled library configuration database backup temporary log application","build dependencies and reproducibility","build"),
        new Check("photos","photo media backup design temporary","camera originals and full resolution","resolution"),
        new Check("photos","photo media backup design temporary","links in video editing projects","timeline"),
        new Check("design","design photo font backup rendering configuration","layers and editable source artwork","layers"),
        new Check("design","design photo font backup rendering configuration","linked artwork or fonts used in layouts","links"),
        new Check("music","media backup configuration","individual recording tracks","tracks"),
        new Check("music","media backup configuration","music project samples and plugins","samples"),
        new Check("games","gamesave configuration database backup library","saved game progress","save"),
        new Check("games","gamesave configuration database backup library","graphics settings or game mods","mods"),
        new Check("web","database configuration temporary backup document","browser bookmarks and settings","bookmarks"),
        new Check("web","database configuration temporary backup document","offline website data and drafts","offline"),
        new Check("other","document photo media database design backup spreadsheet","personal archives","archive"),
        new Check("other","document photo media database design backup spreadsheet","reuse by other applications","reuse")
    );

    static List<Check> options(String family, Domain.Settings settings) {
        return CHECKS.stream().filter(c -> c.matches(family, settings)).toList();
    }

    static String prompt(String name, String family, FileGuide.Topic topic, List<Check> checks) {
        StringBuilder p = new StringBuilder("For the user's selected activities, which check is most relevant before organizing this file? File: ")
            .append(name).append("\nType: ").append(family).append("\nPossible use: ").append(topic.description()).append('\n');
        for (int i = 0; i < checks.size(); i++) {
            var check = checks.get(i);
            p.append((char)('A'+i)).append(". ").append(check.purpose()).append(" - ").append(check.question()).append('\n');
        }
        return p.append("Answer with one letter only.").toString();
    }
}
