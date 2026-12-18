package filesense;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import static filesense.Domain.*;
import static filesense.CoreTest.check;

public class OrganizeTest {
    private static FileItem get(FileService service,String name) throws IOException {
        return service.list("").stream().filter(f->f.name().equals(name)).findFirst().orElseThrow();
    }
    public static void main(String[] args) throws Exception {
        Path base=Files.createTempDirectory(Path.of("data"),"test-organize-");
        Path dir=Files.createDirectory(base.resolve("workspace"));
        var fs=new FileService(base);
        String report="\uBCF4\uACE0\uC11C";
        for (String name:List.of("config.ini","game.exe","progress.sav","report_v2.docx","report.pdf","report (1).pdf",
                    report+"_\uCD5C\uC885\uBCF8.hwp",report+".hwpx","unrelated.docx","a.ini","b.ini","c.ini"))
            Files.writeString(dir.resolve(name),"sample");
        var items=fs.list("");
        var versions=FileContext.variants(items);
        check(versions.size()==5,"English, Korean and copy suffixes");
        check(FileContext.collect(get(fs,"report.pdf"),"document",items,Map.of()).versions().size()==2,"selected versions");
        List<String> group=List.of("a.ini","b.ini","c.ini");
        fs.classify(group,Category.NEEDED,false);
        FileItem cfg=get(fs,"config.ini");
        var context=FileContext.collect(cfg,"configuration",items,fs.entries());
        check(context.kind().equals("game") && context.habit()==Category.NEEDED && context.total()==3,"game and local preference");
        check(context.suggestion("review","configuration")==Category.UNKNOWN,"uncertain overrides habits");
        check(fs.undoNeedsConfirmation() && fs.undo()==3,"batch undo");
        check(!fs.canUndo() && new FileService(base).entries().isEmpty(),"undo persisted");
        fs.classify(group,Category.UNKNOWN,false);
        fs.classify(group,Category.DELETE,false);
        var trash=new DeleteService(fs,p->{throw new AssertionError("stale approval");},()->true);
        var approval=trash.preflight();
        check(fs.undo()==3 && fs.queued().isEmpty(),"undo queue");
        check(trash.execute(approval).stream().noneMatch(Outcome::success),"old approval expired");
        fs.classify(group,Category.NEEDED,false);
        Files.writeString(dir.resolve("c.ini"),"changed");
        try { fs.undo(); throw new AssertionError("modified file"); } catch(Failure expected) {}
        check(fs.entry("a.ini").category()==Category.NEEDED,"failed undo atomic");
        check(PreviewPane.read(fs.policy(),cfg).body().equals("sample"),"text preview");
        ImageIO.write(new BufferedImage(1200,800,BufferedImage.TYPE_INT_RGB),"png",dir.resolve("image.png").toFile());
        check(PreviewPane.read(fs.policy(),get(fs,"image.png")).image().getHeight()<=300,"bounded image");
        try(var zip=new ZipOutputStream(Files.newOutputStream(dir.resolve("report_v2.docx")))) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write("<document><p>Section</p></document>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        check(PreviewPane.read(fs.policy(),get(fs,"report_v2.docx")).body().contains("Section"),"office preview");
        Files.writeString(dir.resolve("fake.jpg"),"text");
        try { PreviewPane.read(fs.policy(),get(fs,"fake.jpg")); throw new AssertionError("conflict preview"); } catch(IOException expected) {}
        try(var model=new QwenGuide(Path.of("models/qwen3"))) {
            boolean selected=model.supportsContext(context);
            check(model.usage().passes()==1 && selected,"context inference");
            check(selected==model.supportsContext(context) && model.usage().hits()==1,"context cache");
            System.out.println("Context decision "+selected);
        }
        System.out.println("OrganizeTest PASS contextual inference, local habits, versions, preview and atomic undo");
    }
}
