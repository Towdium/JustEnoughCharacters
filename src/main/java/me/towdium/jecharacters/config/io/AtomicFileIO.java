package me.towdium.jecharacters.config.io;

import me.towdium.jecharacters.config.core.ConfigLogger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pure Java 8 atomic file I/O utilities: UTF-8 BOM stripping, temp-file atomic replace,
 * corrupt-file backup with bounded retention, and SHA-256 content hashing.
 */
public final class AtomicFileIO {

    private static final int MAX_BACKUPS_PER_FILE = 5;

    private AtomicFileIO() {
    }

    public static String readUtf8(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    /**
     * Atomically writes UTF-8 text to {@code target} by staging in a sibling temp file and moving.
     */
    public static void writeUtf8Atomic(Path target, String content) throws IOException {
        Path absTarget = target.toAbsolutePath();
        Path parent = absTarget.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        String fileName = absTarget.getFileName().toString();
        String nonce = UUID.randomUUID().toString().substring(0, 8);
        Path tempFile = (parent != null ? parent : absTarget).resolve("." + fileName + "." + nonce + ".tmp");
        byte[] bytes = (content != null ? content : "").getBytes(StandardCharsets.UTF_8);
        boolean moved = false;
        try {
            Files.write(tempFile, bytes);
            try {
                Files.move(tempFile, absTarget, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, absTarget, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /**
     * Copies a corrupt or pre-migration file to a timestamped {@code .bak} sibling and prunes old backups.
     *
     * @return path of the backup created, or {@code null} if source does not exist or backup failed.
     */
    public static Path backupFile(Path source, String tag) {
        if (source == null || !Files.isRegularFile(source)) {
            return null;
        }
        Path abs = source.toAbsolutePath();
        Path parent = abs.getParent();
        if (parent == null) {
            return null;
        }
        String baseName = abs.getFileName().toString();
        String cleanTag = (tag == null || tag.trim().isEmpty()) ? "backup" : tag.trim();
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
        Path backup = parent.resolve(baseName + "." + cleanTag + "." + stamp + ".bak");
        try {
            Files.copy(abs, backup, StandardCopyOption.REPLACE_EXISTING);
            pruneOldBackups(parent, baseName + "." + cleanTag + ".");
            return backup;
        } catch (IOException e) {
            ConfigLogger.Holder.get().warn("Failed to create backup for " + abs, e);
            return null;
        }
    }

    private static void pruneOldBackups(Path dir, String prefix) {
        List<Path> backups = new ArrayList<Path>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                String name = entry.getFileName().toString();
                if (name.startsWith(prefix) && name.endsWith(".bak") && Files.isRegularFile(entry)) {
                    backups.add(entry);
                }
            }
        } catch (IOException ignored) {
            return;
        }
        if (backups.size() <= MAX_BACKUPS_PER_FILE) {
            return;
        }
        Collections.sort(backups, new Comparator<Path>() {
            @Override
            public int compare(Path a, Path b) {
                return a.getFileName().toString().compareTo(b.getFileName().toString());
            }
        });
        int toDelete = backups.size() - MAX_BACKUPS_PER_FILE;
        for (int i = 0; i < toDelete; i++) {
            try {
                Files.deleteIfExists(backups.get(i));
            } catch (IOException ignored) {
            }
        }
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((text != null ? text : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                int v = b & 0xFF;
                if (v < 16) {
                    sb.append('0');
                }
                sb.append(Integer.toHexString(v));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(text != null ? text.hashCode() : 0);
        }
    }
}
