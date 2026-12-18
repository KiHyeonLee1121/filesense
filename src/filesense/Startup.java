package filesense;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

record Startup(Path project, FileService files, Dictionary dictionary, List<Domain.FileItem> items,
               InferencePlan plan, Models models) {
    enum Phase {
        SYSTEM(.07), PROFILE(.17), MINILM(.30), VERIFY(.51), QWEN(.71), FILES(.88), SCREEN(.95),
        READY(1), LIMITED(1), BASIC(1);
        final double fraction;
        Phase(double fraction) { this.fraction = fraction; }
    }

    record Models(SemanticAnalyzer semantic, QwenGuide qwen) implements AutoCloseable {
        static Models open(Path root, Dictionary dictionary, InferencePlan plan, Consumer<Phase> progress) {
            progress.accept(Phase.MINILM);
            SemanticAnalyzer mini = SemanticAnalyzer.open(root, dictionary, plan);
            QwenGuide qwen = null;
            progress.accept(Phase.VERIFY);
            try {
                qwen = new QwenGuide(root.resolve("qwen3"), plan, () -> progress.accept(Phase.QWEN));
            } catch (Exception | LinkageError e) {
                System.err.println("QWEN_UNAVAILABLE: " + e.getClass().getSimpleName());
            }
            return new Models(mini, qwen);
        }

        Phase result() {
            if (qwen == null && !semantic.available()) return Phase.BASIC;
            return qwen != null && semantic.available() ? Phase.READY : Phase.LIMITED;
        }

        @Override public void close() {
            semantic.close();
            if (qwen != null) qwen.close();
        }
    }

    static Startup prepare(Path project, Consumer<Phase> progress) throws IOException {
        return prepare(project, FileService.desktop(project), progress);
    }
    static Startup prepare(Path project, FileService files, Consumer<Phase> progress) throws IOException {
        Dictionary dictionary = new Dictionary();
        progress.accept(Phase.PROFILE);
        var plan = InferencePlan.Hardware.detect().resolve(files.settings().performance());
        Models models = Models.open(project.resolve("models"),dictionary,plan,progress);
        try {
            progress.accept(Phase.FILES);
            var items = files.list(files.initialFolder());
            progress.accept(Phase.SCREEN);
            return new Startup(project,files,dictionary,items,plan,models);
        } catch (IOException | RuntimeException | LinkageError e) {
            models.close();
            throw e;
        }
    }
}
