package filesense;

import static filesense.CoreTest.check;
import static filesense.FormatCheck.Status.*;
import java.util.HexFormat;

public final class FormatTest {
    public static void main(String[] args) throws Exception {
        var pdf = "%PDF-1.7".getBytes();
        check(FormatCheck.classify("x.pdf",pdf).status()==MATCH,"pdf");
        check(FormatCheck.classify("x.jpg",pdf).conflict(),"false photo");
        check(FormatCheck.classify("x.tmp",pdf).conflict(),"cache warning");
        check(FormatCheck.classify("blob",pdf).status()==HINT,"no extension");
        check(FormatCheck.classify("x.dll","sample".getBytes()).conflict(),"text dll");
        check(FormatCheck.classify("x.csv","data".getBytes()).status()==MATCH,"text");
        check(FormatCheck.classify("x.zip",new byte[0]).status()==EMPTY,"empty");
        check(FormatCheck.classify("x.docx",HexFormat.of().parseHex("504b0304")).status()==MATCH,"container");
        check(FormatCheck.classify("x.bin",new byte[]{0,1,2}).status()==UNKNOWN,"binary");
        var root = java.nio.file.Path.of("data", "test-header-" + java.util.UUID.randomUUID());
        var cache = java.nio.file.Files.createDirectories(root.resolve("workspace/cache"));
        java.nio.file.Files.write(cache.resolve("note.tmp"), pdf);
        var files = new FileService(root);
        files.classify(java.util.List.of("cache/note.tmp"), Domain.Category.DELETE, false);
        var deletion = new DeleteService(files, p -> { throw new AssertionError(); }, () -> true);
        var approval = deletion.preflight();
        check(approval.format("cache/note.tmp").conflict(), "warning at approval");
        deletion.cancel(approval);
        check(java.nio.file.Files.exists(cache.resolve("note.tmp")), "no changes");
        System.out.println("FormatTest PASS");
    }
}
