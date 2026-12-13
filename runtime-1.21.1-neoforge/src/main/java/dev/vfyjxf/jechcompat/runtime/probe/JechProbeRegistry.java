package dev.vfyjxf.jechcompat.runtime.probe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Records live JECh hook invocations across global session and per-step probe windows (L2 verification). */
public final class JechProbeRegistry {

    public record HookEvent(
            long seq,
            String hookName,
            String detail,
            boolean positiveResult,
            String callerClass,
            long timestampMs
    ) {}

    private static final int MAX_EVENTS = 16384;
    private static final Deque<HookEvent> ALL_EVENTS = new ArrayDeque<>(MAX_EVENTS);
    private static final AtomicLong SEQUENCE = new AtomicLong(0L);
    private static final Map<String, Long> WINDOW_START_SEQ = new ConcurrentHashMap<>();
    private static final StackWalker STACK_WALKER = StackWalker.getInstance();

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
        if (windowId != null && !windowId.isBlank()) {
            WINDOW_START_SEQ.put(windowId, SEQUENCE.get());
        }
    }

    public static List<HookEvent> eventsInWindow(String windowId) {
        boolean all = windowId == null || windowId.isBlank() || "session".equalsIgnoreCase(windowId);
        long startSeq = all ? 0L : WINDOW_START_SEQ.getOrDefault(windowId, 0L);
        List<HookEvent> result = new ArrayList<>();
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
            boolean callerMatch = callerPrefix == null || callerPrefix.isBlank()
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
        return STACK_WALKER.walk(frames -> frames
                .map(StackWalker.StackFrame::getClassName)
                .filter(name -> !name.startsWith("dev.vfyjxf.jechcompat.")
                        && !name.startsWith("me.towdium.jecharacters.")
                        && !name.startsWith("java.")
                        && !name.startsWith("jdk.")
                        && !name.startsWith("sun."))
                .findFirst()
                .orElse("unknown"));
    }
}
