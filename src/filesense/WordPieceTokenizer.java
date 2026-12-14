package filesense;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.Normalizer;
import java.util.*;

public final class WordPieceTokenizer {
    private final Map<String, Integer> vocabulary = new HashMap<>();
    public WordPieceTokenizer(Path vocab) throws IOException {
        List<String> lines = Files.readAllLines(vocab, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) vocabulary.put(lines.get(i), i);
        if (!Objects.equals(vocabulary.get("[CLS]"), 101) || !Objects.equals(vocabulary.get("[SEP]"), 102)) throw new IOException("TOKENIZER_INVALID");
    }
    public long[] encode(String input) {
        String normalized = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder basic = new StringBuilder();
        normalized.codePoints().forEach(cp -> {
            int type = Character.getType(cp);
            if (type == Character.NON_SPACING_MARK || cp == 0 || cp == 0xfffd) return;
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) { basic.append(' '); return; }
            if (type == Character.CONTROL || type == Character.FORMAT) return;
            boolean punctuation = (cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64) || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126)
                || type == Character.CONNECTOR_PUNCTUATION || type == Character.DASH_PUNCTUATION || type == Character.START_PUNCTUATION || type == Character.END_PUNCTUATION || type == Character.OTHER_PUNCTUATION || type == Character.INITIAL_QUOTE_PUNCTUATION || type == Character.FINAL_QUOTE_PUNCTUATION;
            boolean chinese = (cp >= 0x4e00 && cp <= 0x9fff) || (cp >= 0x3400 && cp <= 0x4dbf) || (cp >= 0x20000 && cp <= 0x2fa1f) || (cp >= 0xf900 && cp <= 0xfaff);
            if (punctuation || chinese) basic.append(' '); basic.appendCodePoint(cp); if (punctuation || chinese) basic.append(' ');
        });
        List<Long> ids = new ArrayList<>(); ids.add(101L);
        for (String word : basic.toString().trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            List<Long> pieces = new ArrayList<>(); boolean unknown = word.length() > 100; int start = 0;
            while (!unknown && start < word.length()) {
                Integer token = null; int end = word.length();
                while (start < end) { token = vocabulary.get((start == 0 ? "" : "##") + word.substring(start, end)); if (token != null) break; end--; }
                if (token == null) unknown = true; else { pieces.add(token.longValue()); start = end; }
            }
            if (unknown) pieces = List.of(100L);
            for (long id : pieces) { if (ids.size() >= 255) break; ids.add(id); }
            if (ids.size() >= 255) break;
        }
        ids.add(102L); return ids.stream().mapToLong(Long::longValue).toArray();
    }
}
