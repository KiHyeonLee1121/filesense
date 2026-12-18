package filesense;

import java.lang.management.ManagementFactory;
import java.util.*;
import static filesense.Domain.Performance;
import static filesense.Messages.text;

record InferencePlan(Performance mode, int threads, int cacheSize, boolean prefetch) {
    static final long GIB = 1L << 30;

    record Hardware(int cpus, long total, long free) {
        Hardware { cpus = Math.max(1, cpus); }

        static Hardware detect() {
            int cpus = Runtime.getRuntime().availableProcessors();
            try {
                if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean bean)
                    return new Hardware(cpus, bean.getTotalMemorySize(), bean.getFreeMemorySize());
            } catch (RuntimeException | LinkageError ignored) { }
            return new Hardware(cpus, -1, -1);
        }

        private Performance automatic() {
            if (cpus >= 12 && total >= 14 * GIB && free >= 4 * GIB) return Performance.HIGH;
            if (cpus >= 6 && total >= 7 * GIB && free >= 2 * GIB) return Performance.BALANCED;
            return Performance.ECO;
        }

        InferencePlan resolve(Performance request) {
            Performance mode = request == Performance.AUTO ? automatic() : request;
            int target = switch (mode) {
                case ECO -> 2;
                case HIGH -> 8;
                default -> 4;
            };
            int threads = Math.min(target, Math.max(1, cpus - 1));
            int limit = mode == Performance.ECO ? 64 : mode == Performance.HIGH ? 512 : 256;
            return new InferencePlan(mode, threads, limit, mode == Performance.HIGH);
        }

        String describe() { return text("perf.hardware", cpus, memory(total), memory(free)); }
        private static String memory(long bytes) {
            return bytes < 0 ? text("perf.unknown") : String.format(Locale.ROOT, "%.1f GiB",bytes/(double)GIB);
        }
    }

    static InferencePlan automatic() { return Hardware.detect().resolve(Performance.AUTO); }
    int miniThreads() { return Math.min(threads, mode == Performance.ECO ? 1 : 2); }
    String display() { return text("perf." + mode); }
    String describe() { return text("perf.plan", display(), threads, miniThreads(), cacheSize); }

    <K,V> Map<K,V> cache() {
        return new LinkedHashMap<>(64, .75f, true) {
            private static final long serialVersionUID = 1L;
            @Override protected boolean removeEldestEntry(Map.Entry<K,V> e) { return size() > cacheSize; }
        };
    }
}
