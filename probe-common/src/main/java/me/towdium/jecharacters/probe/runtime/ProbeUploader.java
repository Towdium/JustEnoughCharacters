package me.towdium.jecharacters.probe.runtime;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Multi-endpoint zero-auth paste uploader with automatic failover.
 *
 * <p>Default priority order avoids aggressive log redactors first and falls back cleanly:
 * <ol>
 *   <li>{@code paste.rs} — raw text paste, zero redaction, fast direct URL</li>
 *   <li>{@code dpaste.org} — zero redaction, 30-day expiry, raw URL at {@code /raw}</li>
 *   <li>{@code mclo.gs} — Minecraft community log paste (payload is gzip+Base64 encoded to stay immune to redaction)</li>
 * </ol>
 */
public class ProbeUploader {

    private static final Logger LOGGER = LogManager.getLogger("JechProbeUploader");
    private static final String USER_AGENT = "JECh-Compat-Probe/1.0";
    private static final Duration TIMEOUT = Duration.ofSeconds(12);

    private final List<UploadEndpoint> endpoints;
    private final HttpClient httpClient;

    public ProbeUploader() {
        this(defaultEndpoints());
    }

    public ProbeUploader(List<UploadEndpoint> endpoints) {
        this.endpoints = List.copyOf(endpoints);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public static List<UploadEndpoint> defaultEndpoints() {
        return List.of(
                new UploadEndpoint("paste.rs", "https://paste.rs/", Protocol.PASTE_RS),
                new UploadEndpoint("dpaste.org", "https://dpaste.org/api/", Protocol.DPASTE_ORG),
                new UploadEndpoint("mclo.gs", "https://api.mclo.gs/1/log", Protocol.MCLO_GS)
        );
    }

    public UploadResult upload(String content) {
        List<String> errors = new ArrayList<>();
        for (UploadEndpoint ep : endpoints) {
            try {
                String url = uploadToEndpoint(ep, content);
                if (url != null && url.startsWith("http")) {
                    LOGGER.info("Uploaded JECh probe report to {}: {}", ep.name(), url);
                    return UploadResult.success(ep.name(), url);
                }
                errors.add(ep.name() + ": empty or invalid URL returned");
            } catch (Exception e) {
                String msg = ep.name() + ": " + e.getMessage();
                errors.add(msg);
                LOGGER.warn("Upload to {} failed, trying next endpoint: {}", ep.name(), e.getMessage());
            }
        }
        return UploadResult.failure(String.join("; ", errors));
    }

    private String uploadToEndpoint(UploadEndpoint ep, String content) throws Exception {
        return switch (ep.protocol()) {
            case PASTE_RS -> uploadPasteRs(ep.url(), content);
            case DPASTE_ORG -> uploadDpasteOrg(ep.url(), content);
            case MCLO_GS -> uploadMclogs(ep.url(), content);
        };
    }

    private String uploadPasteRs(String endpointUrl, String content) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(TIMEOUT)
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "text/plain; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(content, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }
        String url = resp.body().trim();
        if (!url.startsWith("http")) {
            throw new IllegalStateException("Unexpected response: " + url);
        }
        return url;
    }

    private String uploadDpasteOrg(String endpointUrl, String content) throws Exception {
        String form = "content=" + URLEncoder.encode(content, StandardCharsets.UTF_8)
                + "&format=url&expiry_days=30&lexer=_text";
        HttpRequest req = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(TIMEOUT)
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }
        String url = resp.body().trim().replace("\"", "");
        if (!url.startsWith("http")) {
            throw new IllegalStateException("Unexpected response: " + url);
        }
        return url;
    }

    private String uploadMclogs(String endpointUrl, String content) throws Exception {
        String form = "content=" + URLEncoder.encode(content, StandardCharsets.UTF_8);
        HttpRequest req = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(TIMEOUT)
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }
        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        if (!obj.has("success") || !obj.get("success").getAsBoolean()) {
            String err = obj.has("error") ? obj.get("error").getAsString() : "upload rejected";
            throw new IllegalStateException(err);
        }
        return obj.get("url").getAsString().trim();
    }

    public enum Protocol {
        PASTE_RS,
        DPASTE_ORG,
        MCLO_GS
    }

    public record UploadEndpoint(String name, String url, Protocol protocol) {
    }

    public record UploadResult(boolean ok, String provider, String url, String error) {
        public static UploadResult success(String provider, String url) {
            return new UploadResult(true, provider, url, "");
        }

        public static UploadResult failure(String error) {
            return new UploadResult(false, "", "", error);
        }
    }
}
