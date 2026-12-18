package filesense;

import java.util.Locale;
import static filesense.Messages.text;

record InferenceTiming(QwenGuide.Usage usage, SemanticAnalyzer.Result mini) {
    private static String elapsed(double millis) {
        return String.format(Locale.ROOT, "%.1f ms", millis);
    }

    String display() {
        String qwen;
        if (usage == null) qwen = text("perf.failed");
        else if (usage.passes() == 0) qwen = text(usage.hits() > 0 ? "perf.cached" : "perf.skipped");
        else {
            qwen = elapsed(usage.nanos() / 1_000_000d);
            if (usage.hits() > 0) qwen = text("perf.mixed", qwen);
        }
        String other = switch (mini.status()) {
            case "MODEL_UNAVAILABLE" -> text("perf.failed");
            case "OK" -> mini.cached() ? text("perf.cached") : elapsed(mini.millis());
            default -> text("perf.skipped");
        };
        return text("perf.timing", qwen, other);
    }

    String details(InferencePlan plan) {
        String calls = usage == null ? "" : "\n" + text("perf.usage",usage.passes(),usage.hits());
        return text("perf.titleTime") + "\n" + display() + calls + "\n" + plan.describe() + "\n" + text("perf.note");
    }
}
