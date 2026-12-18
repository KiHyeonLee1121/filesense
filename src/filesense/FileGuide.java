package filesense;

import java.util.*;
import static filesense.Messages.text;

// The LLM can choose a topic, never an operation, destination, or arbitrary UI text.
final class FileGuide {
    record Topic(String key, String description, String families) {
        boolean applies(String family) {
            return Arrays.asList(families.split(" ")).contains(family);
        }
    }

    private static final List<Topic> TOPICS = List.of(
        new Topic("school", "homework or class notes", "document spreadsheet source backup"),
        new Topic("budget", "budget or spending", "spreadsheet document database"),
        new Topic("report", "report or presentation", "document spreadsheet backup"),
        new Topic("receipt", "receipt or invoice", "document photo spreadsheet"),
        new Topic("resume", "resume or CV", "document"),
        new Topic("meeting", "meeting minutes or recording", "document media"),
        new Topic("autosave", "automatic recovery copy", "backup temporary document unknown"),
        new Topic("preview", "thumbnail or preview", "temporary photo unknown"),
        new Topic("graphics", "graphics or display settings", "configuration unknown"),
        new Topic("progress", "game progress", "gamesave unknown backup database"),
        new Topic("installer", "installer or update package", "application backup"),
        new Topic("error", "crash or error log", "log document unknown"),
        new Topic("capture", "screen capture", "photo media"),
        new Topic("voice", "voice memo", "media"),
        new Topic("original", "editable design project", "design photo backup"),
        new Topic("contact", "address book or contacts", "database spreadsheet document"),
        new Topic("password", "passwords or credentials", "database document spreadsheet configuration unknown"),
        new Topic("other", "miscellaneous", "")
    );
    static final Topic OTHER = TOPICS.get(TOPICS.size() - 1);

    static List<Topic> options(String family) {
        var choices = new ArrayList<Topic>();
        for (Topic topic : TOPICS) if (topic.applies(family)) choices.add(topic);
        choices.add(OTHER);
        return choices;
    }

    static String prompt(String path, List<Topic> choices) {
        StringBuilder prompt = new StringBuilder("What does the name \"" + path + "\" most likely mean? Pick the closest meaning.\n");
        boolean bilingual = path.matches(".*\\p{IsHangul}.*") || choices.size() > 8;
        for (int i = 0; i < choices.size(); i++) {
            Topic option = choices.get(i);
            prompt.append((char)('A' + i)).append(". ").append(option.description());
            if (bilingual) prompt.append(" / ").append(text("label." + option.key()));
            prompt.append('\n');
        }
        return prompt.append("Answer with the letter only.").toString();
    }

    static boolean supported(Topic topic, String name) {
        if (topic == OTHER) return false;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        return java.util.regex.Pattern.compile(Messages.pattern("cue." + topic.key()), java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(stem).find();
    }

    static String render(Domain.FileItem file, RiskEngine.Assessment assessment, String family, Topic topic) {
        return render(file, assessment, family, topic, "");
    }

    static String action(Domain.FileItem file, RiskEngine.Assessment assessment) {
        return switch (file.entry().category()) {
            case NEEDED -> text("guide.protected");
            case DELETE -> text("guide.pending");
            case UNKNOWN -> text("guide.held");
            default -> switch (assessment.guidance()) {
                case CANDIDATE -> text("guide.candidate");
                case UNKNOWN -> text("guide.hold");
                case CAUTION -> text("guide.caution");
            };
        };
    }

    static String render(Domain.FileItem file, RiskEngine.Assessment assessment, String family, Topic topic, String tip) {
        return render(file, assessment, family, topic, tip, null);
    }

    static String render(Domain.FileItem file, RiskEngine.Assessment assessment, String family, Topic topic, String tip, QwenGuide.Translation translated) {
        return render(file,assessment,family,topic,tip,translated,"");
    }

    static String render(Domain.FileItem file, RiskEngine.Assessment assessment, String family, Topic topic, String tip,
                         QwenGuide.Translation translated, String contextual) {
        String action = action(file, assessment);
        String ext = Dictionary.extension(file.name());
        String hint = !contextual.isEmpty() ? contextual : translated != null ? translated.korean() : topic != OTHER ? text("topic." + topic.key())
            : Set.of("ini","hwp","hwpx","zip","7z","crdownload","part").contains(ext) ? text("ext." + ext) : text("check." + family);
        if (tip.isEmpty() && topic == OTHER && !family.equals("unknown") && assessment.guidance()==Domain.Guidance.CAUTION)
            tip = text("before." + family);
        String explanation = hint + "\n" + text("guide.loss") + "   " + assessment.impact();
        if (!tip.isEmpty()) explanation += "\n" + tip;
        if (file.entry().category() != Domain.Category.NONE) return action + "\n\n" + explanation;
        if (!tip.isEmpty() && assessment.guidance() == Domain.Guidance.CAUTION) return explanation;
        return explanation + "\n\n" + action;
    }
}
