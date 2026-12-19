package me.towdium.jecharacters.config.io;

import me.towdium.jecharacters.config.core.ConfigLogger;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lightweight, debounced {@link WatchService} daemon for hot-reloading Fabric config edits on disk.
 * <p>Uses exact SHA-256 content-digest comparison against the last self-written text so self-saves
 * never trigger redundant reload storms even under delayed OS filesystem notifications.
 */
public final class ConfigFileWatcher implements Closeable {

    private final Path targetFile;
    private final String targetFileName;
    private final Runnable onExternalChange;
    private final long debounceMs;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile WatchService watchService;
    private volatile Thread watchThread;
    private volatile String lastKnownHash = "";
    private volatile long suppressUntilMs = 0L;

    public ConfigFileWatcher(Path targetFile, Runnable onExternalChange, long debounceMs) {
        this.targetFile = targetFile.toAbsolutePath();
        this.targetFileName = this.targetFile.getFileName().toString();
        this.onExternalChange = onExternalChange;
        this.debounceMs = Math.max(50L, debounceMs);
    }

    public void recordWrittenContent(String content) {
        this.lastKnownHash = AtomicFileIO.sha256Hex(content);
        this.suppressUntilMs = System.currentTimeMillis() + 600L;
    }

    public void recordObservedContent(String content) {
        this.lastKnownHash = AtomicFileIO.sha256Hex(content);
    }

    public boolean start() {
        if (!running.compareAndSet(false, true)) {
            return true;
        }
        Path parent = targetFile.getParent();
        if (parent == null) {
            running.set(false);
            return false;
        }
        try {
            Files.createDirectories(parent);
            WatchService ws = FileSystems.getDefault().newWatchService();
            parent.register(
                    ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY
            );
            this.watchService = ws;
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    watchLoop(ws);
                }
            }, "JECH-ConfigWatcher-" + targetFileName);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            this.watchThread = t;
            t.start();
            return true;
        } catch (Exception e) {
            running.set(false);
            ConfigLogger.Holder.get().warn("Config hot-reload watcher unavailable for " + targetFile + "; continuing without file watch", e);
            return false;
        }
    }

    private void watchLoop(WatchService ws) {
        boolean pendingEvent = false;
        long lastEventMs = 0L;
        while (running.get()) {
            try {
                WatchKey key = pendingEvent
                        ? ws.poll(debounceMs, TimeUnit.MILLISECONDS)
                        : ws.take();
                if (key != null) {
                    for (WatchEvent<?> event : key.pollEvents()) {
                        WatchEvent.Kind<?> kind = event.kind();
                        if (kind == StandardWatchEventKinds.OVERFLOW) {
                            pendingEvent = true;
                            lastEventMs = System.currentTimeMillis();
                            continue;
                        }
                        Object ctx = event.context();
                        if (ctx instanceof Path && targetFileName.equals(((Path) ctx).getFileName().toString())) {
                            pendingEvent = true;
                            lastEventMs = System.currentTimeMillis();
                        }
                    }
                    if (!key.reset()) {
                        break;
                    }
                }
                if (pendingEvent && (System.currentTimeMillis() - lastEventMs >= debounceMs)) {
                    pendingEvent = false;
                    handleDebouncedEvent();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ClosedWatchServiceException e) {
                break;
            } catch (Exception e) {
                ConfigLogger.Holder.get().warn("Error in JECH config file watcher", e);
            }
        }
    }

    private void handleDebouncedEvent() {
        if (!Files.isRegularFile(targetFile)) {
            return;
        }
        try {
            String raw = AtomicFileIO.readUtf8(targetFile);
            String digest = AtomicFileIO.sha256Hex(raw);
            if (digest.equals(lastKnownHash)) {
                return;
            }
            if (System.currentTimeMillis() < suppressUntilMs && digest.equals(lastKnownHash)) {
                return;
            }
            lastKnownHash = digest;
            if (onExternalChange != null) {
                onExternalChange.run();
            }
        } catch (IOException e) {
            // Editor may still hold an exclusive lock momentarily; ignore transient read error.
            ConfigLogger.Holder.get().warn("Transient read error while watching " + targetFile + ": " + e.getMessage());
        }
    }

    @Override
    public void close() {
        running.set(false);
        WatchService ws = this.watchService;
        this.watchService = null;
        if (ws != null) {
            try {
                ws.close();
            } catch (IOException ignored) {
            }
        }
        Thread t = this.watchThread;
        this.watchThread = null;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
        }
    }
}
