package dev.vfyjxf.jechcompat.runtime.probe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Records live JECh hook invocations across global session and per-step probe windows (Java 8 compatible). */
public final class JechProbeRegistry {

    public static final class HookEvent {
        private final long seq;
        private final String hookName;
        private final String detail;
        private final boolean positiveResult;
        private final String callerClass;
        private final long timestampMs;

        public HookEvent(long seq, String hookName, String detail, boolean positiveResult, String callerClass, long timestampMs) {
            this.seq = seq;
            this.hookName = hookName;
            this.detail = detail;
            this.positiveResult = positiveResult;
            this.callerClass = callerClass;
            this.timestampMs = timestampMs;
        }

        public long seq() { return seq; }
        public String hookName() { return hookName; }
        public String detail() { return detail; }
        public boolean positiveResult() { return positiveResult; }
        public String callerClass() { return callerClass; }
        public long timestampMs() { return timestampMs; }
    }

    private static final int MAX_EVENTS = 16384;
    private static final Deque<HookEvent> ALL_EVENTS = new ArrayDeque<HookEvent>(MAX_EVENTS);
    private static final AtomicLong SEQUENCE = new AtomicLong(0L);
    private static final Map<String, Long> WINDOW_START_SEQ = new ConcurrentHashMap<String, Long>();

    private JechProbeRegistry() {}

    public static void record(String hookName, String detail, boolean positiveResult) {
        String caller = findExternalCaller();
        long seq = SEQUENCE.incrementAndGet();
        HookEvent event = new HookEvent(seq, hookName, detail, positiveResult, caller, System.currentTimeMillis());
        synchronized (ALL_EVENTS) {
            if (ALL_EVENTS.size() >= MAX_EVENTS) {
                ALL_EVENTS.removeFirst();
            }
            ALL_EVENTS.addLast(event);
        }
    }

    public static void startWindow(String windowId) {
        if (windowId != null && !windowId.trim().isEmpty()) {
            WINDOW_START_SEQ.put(windowId, SEQUENCE.get());
        }
    }

    public static List<HookEvent> eventsInWindow(String windowId) {
        boolean all = windowId == null || windowId.trim().isEmpty() || "session".equalsIgnoreCase(windowId);
        Long boxed = all ? null : WINDOW_START_SEQ.get(windowId);
        long startSeq = boxed != null ? boxed.longValue() : 0L;
        List<HookEvent> result = new ArrayList<HookEvent>();
        synchronized (ALL_EVENTS) {
            for (HookEvent e : ALL_EVENTS) {
                if (e.seq() > startSeq) {
                    result.add(e);
                }
            }
        }
        return result;
    }

    public static int countMatching(String windowId, List<String> hookNames, String callerPrefix) {
        List<HookEvent> events = eventsInWindow(windowId);
        int count = 0;
        for (HookEvent e : events) {
            boolean hookMatch = hookNames == null || hookNames.isEmpty() || hookNames.contains(e.hookName());
            boolean callerMatch = callerPrefix == null || callerPrefix.trim().isEmpty()
                    || (e.callerClass() != null && e.callerClass().startsWith(callerPrefix));
            if (hookMatch && callerMatch) {
                count++;
            }
        }
        return count;
    }

    public static void clearAll() {
        synchronized (ALL_EVENTS) {
            ALL_EVENTS.clear();
        }
        WINDOW_START_SEQ.clear();
    }

    private static String findExternalCaller() {
        StackTraceElement[] stack = Thread.currentThread().getStackTrace();
        for (StackTraceElement ste : stack) {
            String name = ste.getClassName();
            if (!name.startsWith("dev.vfyjxf.jechcompat.")
                    && !name.startsWith("me.towdium.jecharacters.")
                    && !name.startsWith("java.")
                    && !name.startsWith("jdk.")
                    && !name.startsWith("sun.")) {
                return name;
            }
        }
        return "unknown";
    }
}
