package filesense;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

// Byte-level BPE. Control tokens are inserted only by the chat formatter.
final class QwenTokenizer {
    private static final Pattern PIECE = Pattern.compile(
        "(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}| ?[^\\s\\p{L}\\p{N}]+[\\r\\n]*|\\s*[\\r\\n]+|\\s+(?!\\S)|\\s+",
        Pattern.UNICODE_CHARACTER_CLASS);
    private final int[] bytes = new int[256];
    private record Merge(int rank, int id) {}
    private final Map<Long, Merge> merges = new HashMap<>(220000);

    QwenTokenizer(Path file) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            for (int i = 0; i < bytes.length; i++) bytes[i] = in.readUnsignedByte();
            for (int rank = 0; rank < 151387; rank++) {
                merges.put(key(in.readInt(), in.readInt()), new Merge(rank, in.readInt()));
            }
            if (in.read() != -1) throw new IOException("BAD_BPE");
        }
    }

    private static long key(int left, int right) {
        return ((long) left << 32) | (right & 0xffffffffL);
    }

    List<Integer> encode(String input) {
        var result = new ArrayList<Integer>();
        var matcher = PIECE.matcher(input);
        while (matcher.find()) {
            byte[] raw = matcher.group().getBytes(StandardCharsets.UTF_8);
            int n = raw.length;
            int[] ids = new int[n];
            for (int i = 0; i < n; i++) ids[i] = bytes[raw[i] & 255];
            while (n > 1) {
                Merge best = null;
                int at = 0;
                for (int i = 0; i < n - 1; i++) {
                    Merge pair = merges.get(key(ids[i], ids[i+1]));
                    if (pair != null && (best == null || pair.rank < best.rank)) {
                        best = pair;
                        at = i;
                    }
                }
                if (best == null) break;
                ids[at] = best.id;
                System.arraycopy(ids, at + 2, ids, at + 1, n - at - 2);
                n--;
            }
            for (int i = 0; i < n; i++) result.add(ids[i]);
        }
        return result;
    }

    long[] chat(String request) {
        var ids = new ArrayList<Integer>();
        ids.add(151644);
        ids.addAll(encode("user\n" + request));
        ids.add(151645);
        ids.add(198);
        ids.add(151644);
        ids.addAll(encode("assistant\n"));
        ids.add(151667);
        ids.addAll(encode("\n\n"));
        ids.add(151668);
        ids.addAll(encode("\n\n"));
        return ids.stream().mapToLong(Integer::longValue).toArray();
    }
}
