package me.towdium.jecharacters.ui.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Java 8 async Pastebin uploader supporting mclo.gs, dpaste.org, and paste.rs
 * with zero external dependencies.
 */
public final class PasteUploader {

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final Pattern JSON_URL_PATTERN = Pattern.compile("\"url\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_ERROR_PATTERN = Pattern.compile("\"error\"\\s*:\\s*\"([^\"]+)\"");

    public enum PasteService {
        MCLOGS("mclo.gs", "Minecraft 官方日志托管 (mclo.gs)"),
        DPASTE("dpaste.org", "dpaste.org (保留 7 天，JSON 高亮)"),
        PASTE_RS("paste.rs", "paste.rs (轻量直链粘贴板)");

        private final String label;
        private final String description;

        PasteService(String label, String description) {
            this.label = label;
            this.description = description;
        }

        public String label() {
            return label;
        }

        public String description() {
            return description;
        }
    }

    public static final class UploadResult {
        private final boolean success;
        private final String url;
        private final String message;

        public UploadResult(boolean success, String url, String message) {
            this.success = success;
            this.url = url == null ? "" : url;
            this.message = message == null ? "" : message;
        }

        public boolean success() {
            return success;
        }

        public String url() {
            return url;
        }

        public String message() {
            return message;
        }
    }

    private PasteUploader() {
    }

    public static void uploadAsync(PasteService service, String content, Consumer<UploadResult> onComplete) {
        Thread thread = new Thread(() -> {
            UploadResult res = uploadSync(service, content);
            onComplete.accept(res);
        }, "JECH-PasteUploader");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    public static UploadResult uploadSync(PasteService service, String content) {
        if (content == null || content.trim().isEmpty()) {
            return new UploadResult(false, "", "没有可上传的分析报告内容");
        }
        try {
            switch (service) {
                case DPASTE:
                    return uploadDpaste(content);
                case PASTE_RS:
                    return uploadPasteRs(content);
                case MCLOGS:
                default:
                    return uploadMcLogs(content);
            }
        } catch (IOException e) {
            return new UploadResult(false, "", "上传至 " + service.label() + " 失败: " + e.getMessage());
        } catch (Exception e) {
            return new UploadResult(false, "", "上传异常: " + e.getMessage());
        }
    }

    private static UploadResult uploadMcLogs(String content) throws IOException {
        String body = "content=" + URLEncoder.encode(content, "UTF-8");
        HttpResponse resp = post("https://api.mclo.gs/1/log", "application/x-www-form-urlencoded; charset=UTF-8", body);
        if (resp.code >= 200 && resp.code < 300) {
            Matcher m = JSON_URL_PATTERN.matcher(resp.body);
            if (m.find()) {
                String url = m.group(1).replace("\\/", "/").trim();
                return new UploadResult(true, url, "已上传至 mclo.gs（链接已自动复制）");
            }
            Matcher err = JSON_ERROR_PATTERN.matcher(resp.body);
            if (err.find()) {
                return new UploadResult(false, "", "mclo.gs 返回错误: " + err.group(1));
            }
        }
        return new UploadResult(false, "", "mclo.gs 上传失败 (HTTP " + resp.code + ")");
    }

    private static UploadResult uploadDpaste(String content) throws IOException {
        String body = "content=" + URLEncoder.encode(content, "UTF-8")
                + "&format=url&lexer=json&expires=604800";
        HttpResponse resp = post("https://dpaste.org/api/", "application/x-www-form-urlencoded; charset=UTF-8", body);
        String url = firstUrlLine(resp.body);
        if (resp.code >= 200 && resp.code < 300 && !url.isEmpty()) {
            return new UploadResult(true, url, "已上传至 dpaste.org（链接已自动复制）");
        }
        return new UploadResult(false, "", "dpaste.org 上传失败 (HTTP " + resp.code + ")");
    }

    private static UploadResult uploadPasteRs(String content) throws IOException {
        HttpResponse resp = post("https://paste.rs/", "text/plain; charset=UTF-8", content);
        String url = firstUrlLine(resp.body);
        if (resp.code >= 200 && resp.code < 300 && !url.isEmpty()) {
            return new UploadResult(true, url, "已上传至 paste.rs（链接已自动复制）");
        }
        return new UploadResult(false, "", "paste.rs 上传失败 (HTTP " + resp.code + ")");
    }

    private static String firstUrlLine(String raw) {
        if (raw == null) {
            return "";
        }
        String[] lines = raw.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                return trimmed;
            }
        }
        return "";
    }

    private static HttpResponse post(String endpoint, String contentType, String body) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", contentType);
        conn.setRequestProperty("Accept", "application/json, text/plain");
        conn.setRequestProperty("User-Agent", "JustEnoughCharacters/OreUI");

        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(payload.length);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(payload);
        }

        int code = conn.getResponseCode();
        InputStream stream = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        String responseBody = stream == null ? "" : readAllUtf8(stream);
        conn.disconnect();
        return new HttpResponse(code, responseBody);
    }

    private static String readAllUtf8(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = stream.read(buf)) >= 0) {
                if (n > 0) {
                    bos.write(buf, 0, n);
                }
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static final class HttpResponse {
        final int code;
        final String body;

        HttpResponse(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }
}
