package dev.vfyjxf.jechcompat.runtime.input;

import java.util.concurrent.atomic.AtomicInteger;

/** Blocks real OS input events during automated runs while allowing scripted synthetic calls through. */
public final class RawInputGate {

    private static volatile Object owner;
    private static final AtomicInteger SYNTHETIC_DEPTH = new AtomicInteger(0);

    private RawInputGate() {}

    public static void block(Object token) {
        owner = token;
    }

    public static void unblock(Object token) {
        if (owner == token) {
            owner = null;
        }
    }

    public static boolean blocksNow() {
        return owner != null && SYNTHETIC_DEPTH.get() == 0;
    }

    public static void runSynthetic(Runnable action) {
        SYNTHETIC_DEPTH.incrementAndGet();
        try {
            action.run();
        } finally {
            SYNTHETIC_DEPTH.decrementAndGet();
        }
    }
}
