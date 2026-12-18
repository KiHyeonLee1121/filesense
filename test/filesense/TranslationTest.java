package filesense;
import java.nio.file.Path;
import static filesense.CoreTest.check;

public final class TranslationTest {
    public static void main(String[] args) throws Exception {
        try (var q = new QwenGuide(Path.of("models/qwen3"))) {
            for (String ext : new String[]{"ini","dll","csv"}) {
                var t = q.describe(ext);
                System.out.println(ext+" "+t+" "+q.usage());
                check(t!=null && t.english().contains("."+ext) && t.korean().matches(".*\\p{IsHangul}.*"),"reviewed translation");
                q.resetUsage();
                check(q.describe(ext)==t && q.usage().passes()==0,"translation cache");
            }
            check(q.describe("hwp")==null && q.describe("xyz")==null,"unverified text excluded");
        }
        System.out.println("TranslationTest PASS");
    }
}
