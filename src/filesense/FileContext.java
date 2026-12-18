package filesense;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import static filesense.Domain.*;
import static filesense.Messages.text;

record FileContext(String kind,String clues,String evidence,
                   List<FileItem> versions,Category habit,int matches,int total) {
    private static final Pattern VERSION = Pattern.compile(Messages.pattern("pattern.version"),Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern GAME = Pattern.compile(Messages.pattern("pattern.game"),Pattern.CASE_INSENSITIVE);
    private static final Pattern GRAPHICS = Pattern.compile(Messages.pattern("pattern.graphics"),Pattern.CASE_INSENSITIVE);
    private static final Set<String> DOCS = Set.of("hwp","hwpx","doc","docx","odt","pdf","ppt","pptx","odp");
    private static String stem(String name) {
        int dot = name.lastIndexOf('.');
        String s = Normalizer.normalize(dot>0 ? name.substring(0,dot) : name,Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).strip();
        for (int n=0;n<8;n++) {
            String next = VERSION.matcher(s).replaceFirst("").strip();
            if (next.equals(s) || next.length()<2) break;
            s = next;
        }
        return s.replaceAll("[ _-]+","");
    }
    static List<FileItem> variants(List<FileItem> items) {
        Map<String,List<FileItem>> groups=new TreeMap<>();
        for (FileItem item:items) {
            if (item.directory() || !item.entry().error().isEmpty()) continue;
            String base=stem(item.name()),ext=Dictionary.extension(item.name());
            if (base.length()<2) continue;
            groups.computeIfAbsent(base+"\0"+(DOCS.contains(ext)?"@document":ext),k->new ArrayList<>()).add(item);
        }
        return groups.values().stream().filter(g->g.size()>1)
            .flatMap(g->g.stream().sorted(Comparator.comparingLong(FileItem::modified).reversed())).toList();
    }
    static FileContext collect(FileItem file,String family,List<FileItem> nearby,Map<String,Entry> entries) {
        String ext = Dictionary.extension(file.name()), base = stem(file.name());
        String parent = file.path().substring(0,Math.max(0,file.path().lastIndexOf('/'))).toLowerCase(Locale.ROOT);
        boolean gameDir = GAME.matcher(parent).find(), graphics = GRAPHICS.matcher(file.name()).find();
        int exe=0, libs=0, saves=0, source=0, media=0, project=0;
        List<FileItem> versions = new ArrayList<>();
        for (var f:nearby) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            if (f.path().equals(file.path()) || !f.entry().error().isEmpty()) continue;
            String name = f.name().toLowerCase(Locale.ROOT);
            if (f.directory()) {
                if (Set.of("saves","savegames","savedgames").contains(name)) saves++;
                if (Set.of(".git","node_modules","src").contains(name)) project++;
                continue;
            }
            String other = Dictionary.extension(name);
            switch (other) {
                case "exe" -> exe++;
                case "dll","dylib","so" -> libs++;
                case "sav","save" -> saves++;
                case "java","py","js","ts","cpp","cs" -> source++;
                case "jpg","png","wav","mp4","mp3" -> media++;
            }
            if (Set.of("package.json","pom.xml","build.gradle","requirements.txt").contains(name)) project++;
            if (base.length()>=2 && (other.equals(ext) || DOCS.contains(other) && DOCS.contains(ext))
                    && base.equals(stem(name))) versions.add(f);
        }
        versions.sort(Comparator.comparingLong(FileItem::modified).reversed().thenComparing(FileItem::name));
        int[] votes = new int[Category.values().length];
        int total = 0;
        if (!ext.isBlank()) for (var row:entries.entrySet()) {
            Entry e = row.getValue();
            if (file.path().equalsIgnoreCase(row.getKey()) || e.category()==Category.NONE
                || e.operation()==Operation.FAILED || e.operation()==Operation.COMPLETED
                || !Dictionary.extension(row.getKey().substring(row.getKey().lastIndexOf('/')+1)).equals(ext)) continue;
            votes[e.category().ordinal()]++;
            total++;
        }
        Category habit = Category.NONE;
        if (total>=3) for (var c:Category.values()) if (votes[c.ordinal()]*4>=total*3) habit=c;
        String kind="", clues="", evidence="";
        if (family.equals("configuration") && (gameDir && (exe+saves>0 || graphics) || saves>0 && exe>0)) {
            kind = graphics ? "graphics" : "game";
            clues = (gameDir?"game directory, ":"")+(graphics?"display related filename, ":"")+exe+" executables, "+saves+" game save markers";
            evidence = text("context.game",exe,saves)+(gameDir ? text("context.gameDir"):"")+(graphics ? text("context.graphics"):"");
        } else if ((family.equals("configuration") || family.equals("source")) && project>0 && source>0) {
            kind = family.equals("source") ? "code" : "project";
            clues = project+" project markers and "+source+" source files";
            evidence = text("context.project",project,source);
        } else if (Set.of("library","configuration","log").contains(family) && exe>0 && (libs>0 || family.equals("library"))) {
            kind = family;
            clues = exe+" executables and "+libs+" shared libraries";
            evidence = text("context.program",exe,libs);
        } else if (family.equals("design") && media>=2) {
            kind="design"; clues=media+" image, audio or video files";
            evidence=text("context.design",media);
        } else if (family.equals("temporary") && ("/"+parent+"/").matches(".*/(temp|cache)/.*")) {
            kind="temporary"; clues="cache or temp directory";
            evidence=text("context.cache");
        }
        return new FileContext(kind,clues,evidence,List.copyOf(versions),habit,votes[habit.ordinal()],total);
    }
    String preference() {
        return habit==Category.NONE ? "" : text("context.habit",total,matches,text("category."+habit));
    }
    String risk(FileItem file,RiskEngine.Assessment assessment,boolean uncertain) {
        if (file.entry().category()==Category.NEEDED) return "protected";
        if (uncertain || assessment.guidance()==Guidance.UNKNOWN) return "review";
        if (assessment.guidance()==Guidance.CANDIDATE) return "candidate";
        return "caution";
    }
    Category suggestion(String risk,String family) {
        if (risk.equals("protected")) return Category.NEEDED;
        if (risk.equals("review")) return Category.UNKNOWN;
        if (habit==Category.UNKNOWN && !Set.of("library","gamesave","database","configuration").contains(family)) return Category.UNKNOWN;
        if (habit==Category.NEEDED || Set.of("library","gamesave","source","database","design","configuration").contains(family))
            return Category.NEEDED;
        if (risk.equals("candidate") && habit!=Category.UNKNOWN) return Category.DELETE;
        return Category.UNKNOWN;
    }
}
