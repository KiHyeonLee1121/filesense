package filesense;

import java.nio.file.*;

public final class BasicModeTest {
    public static void main(String[] args) throws Exception {
        Path project = App.locateProject();
        CoreTest.check(!SemanticAnalyzer.open(project.resolve("models"), new Dictionary()).available(), "ONNX library absent fallback");
        CoreTest.check(!new FileService(project.resolve("data")).list("").isEmpty(), "basic explorer without ONNX");
        System.out.println("BasicModeTest PASS runtime classpath excludes ONNX");
    }
}
