package filesense;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static filesense.CoreTest.check;
import static filesense.Domain.*;
import static filesense.Domain.Performance.*;
import static filesense.InferencePlan.GIB;

public final class PerformanceTest {
    public static void main(String[] args) throws Exception {
        var fast = new InferencePlan.Hardware(16, 16*GIB, 6*GIB);
        check(fast.resolve(AUTO).mode() == HIGH, "high tier");
        check(new InferencePlan.Hardware(8,8*GIB,3*GIB).resolve(AUTO).mode()==BALANCED, "balance");
        check(new InferencePlan.Hardware(16,32*GIB,GIB).resolve(AUTO).mode()==ECO, "pressure");
        check(new InferencePlan.Hardware(16,-1,-1).resolve(AUTO).mode()==ECO, "unknown memory");
        check(new InferencePlan.Hardware(1,8*GIB,6*GIB).resolve(HIGH).threads()==1, "bounded");
        var dir = Path.of("data", "test-profile-" + UUID.randomUUID());
        Files.createDirectories(dir.resolve("workspace"));
        Files.writeString(dir.resolve("workspace/safe.txt"), "test");
        FileService service = new FileService(dir);
        service.classify(List.of("safe.txt"), Category.NEEDED, false);
        service.saveSettings(new Settings(Set.of("work"),"large",true,HIGH));
        var loaded = new FileService(dir);
        check(!loaded.readOnly() && loaded.settings().performance()==HIGH,"saved mode");
        Path state = dir.resolve("state/state.dat");
        String previous = Files.readString(state).substring(65).replaceAll("(?m)^performance=HIGH\\R","");
        String hash = HexFormat.of().formatHex(Fingerprint.digest().digest(previous.getBytes(StandardCharsets.UTF_8)));
        Files.writeString(state, hash + "\n" + previous);
        var migrated = new FileService(dir);
        check(!migrated.readOnly() && migrated.settings().performance()==AUTO
            && migrated.settings().purposes().contains("work") && migrated.entry("safe.txt").category()==Category.NEEDED,"legacy");
        var hw = InferencePlan.Hardware.detect();
        System.out.println("DEVICE " + hw + " AUTO " + hw.resolve(AUTO));
        for (var mode : List.of(ECO,BALANCED,HIGH)) {
            var plan = hw.resolve(mode);
            Map<Integer,Integer> entries = plan.cache();
            for (int i=0; i<=plan.cacheSize(); i++) entries.put(i,i);
            check(entries.size()==plan.cacheSize() && !entries.containsKey(0),"LRU cap");
            try (var q = new QwenGuide(Path.of("models/qwen3"),plan);
                 var mini = SemanticAnalyzer.open(Path.of("models"),new Dictionary(),plan)) {
                var first = mini.analyze("budget report");
                var repeat = mini.analyze("budget report");
                check(first.millis()>0 && !first.cached() && repeat.cached() && repeat.millis()==0,"MiniLM cache");
                var checks = PurposeGuide.options("spreadsheet",Settings.defaults());
                var topic = q.predict("budget.csv","spreadsheet");
                check(topic.key().equals("budget"),"topic");
                q.chooseCheck("budget.csv","spreadsheet",topic,checks);
                check(q.usage().passes()==2 && q.usage().nanos()>0 && q.usage().hits()==0,"Qwen timing");
                q.resetUsage();
                q.predict("budget.csv","spreadsheet");
                q.chooseCheck("budget.csv","spreadsheet",topic,checks);
                check(q.usage().passes()==0 && q.usage().nanos()==0 && q.usage().hits()==2,"Qwen cache");
                long[] samples = new long[5];
                for(int i=0;i<samples.length;i++) {
                    q.resetUsage();
                    q.predict("budget_"+i+".csv","spreadsheet");
                    samples[i]=q.usage().nanos()/1000000;
                }
                Arrays.sort(samples);
                System.out.println("BENCH " + plan + " medianMs=" + samples[2] + " samples=" + Arrays.toString(samples));
            }
        }
        System.out.println("PerformanceTest PASS");
    }
}
