package dev.vfyjxf.gradle;

import org.gradle.api.Action;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.RegularFile;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.Provider;
import org.gradle.jvm.toolchain.JavaInstallationMetadata;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaLauncher;
import org.gradle.jvm.toolchain.JavaToolchainService;
import org.jetbrains.annotations.NotNull;

import org.objectweb.asm.ClassReader;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Works around ForgeGradle 7's {@code MavenizerValueSource} dropping JVM proxy properties when
 * forking {@code minecraft-mavenizer} via {@code ExecOperations.javaexec}.
 *
 * <p>ForgeGradle 7 exposes {@code fgtools.configure("mavenizer", ...)} whose {@code javaLauncher}
 * executable is passed directly to {@code javaexec}. Wrapping the Java 25 toolchain launcher in a
 * lightweight script that injects {@code -Dhttp.proxyHost}, {@code -Dhttps.proxyHost},
 * {@code -DsocksProxyHost}, {@code -Dhttp.nonProxyHosts}, {@code -Djava.net.useSystemProxies},
 * SSL properties, and connect/read timeouts guarantees Mavenizer honours proxies configured via
 * Gradle properties, environment variables ({@code HTTP_PROXY}/{@code HTTPS_PROXY}/{@code ALL_PROXY}),
 * or OS system proxy settings — across CLI, CI, and IDE sync.
 */
public class ForgeGradleProxyPlugin implements Plugin<Project> {

    private static final int MAVENIZER_JAVA_VERSION = 25;

    private static final List<String> FORWARDED_PROPERTIES = List.of(
            "http.proxyHost",
            "http.proxyPort",
            "http.proxyUser",
            "http.proxyPassword",
            "http.nonProxyHosts",
            "https.proxyHost",
            "https.proxyPort",
            "https.proxyUser",
            "https.proxyPassword",
            "socksProxyHost",
            "socksProxyPort",
            "socksProxyVersion",
            "socksNonProxyHosts",
            "java.net.useSystemProxies",
            "javax.net.ssl.trustStore",
            "javax.net.ssl.trustStorePassword",
            "javax.net.ssl.trustStoreType",
            "sun.net.client.defaultConnectTimeout",
            "sun.net.client.defaultReadTimeout"
    );

    @Override
    public void apply(@NotNull Project project) {
        project.getPlugins().withId("net.minecraftforge.gradle", plugin -> configureMavenizerProxy(project));
    }

    private static void configureMavenizerProxy(Project project) {
        Object fgTools = project.getExtensions().findByName("fgtools");
        if (fgTools == null) {
            project.getLogger().warn("ForgeGradle 7 'fgtools' extension not found; skipping Mavenizer proxy wrapper.");
            return;
        }

        Map<String, String> proxyProps = collectProxyProperties();
        if (proxyProps.isEmpty()) {
            return;
        }

        JavaToolchainService toolchains = project.getExtensions().getByType(JavaToolchainService.class);
        Provider<JavaLauncher> baseLauncher = toolchains.launcherFor(spec ->
                spec.getLanguageVersion().set(JavaLanguageVersion.of(MAVENIZER_JAVA_VERSION)));

        Provider<JavaLauncher> wrappedLauncher = baseLauncher.map(real -> wrapLauncher(project, real, proxyProps));

        try {
            Method configureMethod = findPublicInterfaceMethod(fgTools.getClass(), "configure", String.class, Action.class);
            Action<Object> configureAction = definition -> {
                try {
                    Method getJavaLauncher = findPublicInterfaceMethod(definition.getClass(), "getJavaLauncher");
                    @SuppressWarnings("unchecked")
                    Property<JavaLauncher> launcherProperty = (Property<JavaLauncher>) getJavaLauncher.invoke(definition);
                    launcherProperty.set(wrappedLauncher);
                } catch (ReflectiveOperationException e) {
                    throw new GradleException("Failed to set proxy-aware JavaLauncher on ForgeGradle 7 mavenizer tool", e);
                }
            };
            configureMethod.invoke(fgTools, "mavenizer", configureAction);
        } catch (ReflectiveOperationException e) {
            throw new GradleException("Failed to configure ForgeGradle 7 'fgtools' for mavenizer proxy forwarding", e);
        }
    }

    private static Method findPublicInterfaceMethod(Class<?> type, String name, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        for (Class<?> cur = type; cur != null; cur = cur.getSuperclass()) {
            Method found = findOnInterfaces(cur.getInterfaces(), name, parameterTypes);
            if (found != null) {
                return found;
            }
        }
        return type.getMethod(name, parameterTypes);
    }

    private static Method findOnInterfaces(Class<?>[] interfaces, String name, Class<?>... parameterTypes) {
        for (Class<?> iface : interfaces) {
            if (Modifier.isPublic(iface.getModifiers())) {
                try {
                    return iface.getMethod(name, parameterTypes);
                } catch (NoSuchMethodException ignored) {
                }
            }
            Method nested = findOnInterfaces(iface.getInterfaces(), name, parameterTypes);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    private static JavaLauncher wrapLauncher(
            Project project,
            JavaLauncher real,
            Map<String, String> proxyProps
    ) {
        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        String fileName = isWindows ? "mavenizer-java.cmd" : "mavenizer-java";
        RegularFile wrapperFile = project.getLayout().getBuildDirectory()
                .file("tmp/fg7-proxy/" + fileName)
                .get();
        Path wrapperPath = wrapperFile.getAsFile().toPath();
        Path agentJarPath = wrapperPath.getParent().resolve("mavenizer-proxy-agent.jar");
        String realExecutable = real.getExecutablePath().getAsFile().getAbsolutePath();

        try {
            Files.createDirectories(wrapperPath.getParent());
            ensureAgentJar(agentJarPath);
            String script = isWindows
                    ? buildWindowsWrapper(realExecutable, agentJarPath.toAbsolutePath().toString(), proxyProps)
                    : buildUnixWrapper(realExecutable, agentJarPath.toAbsolutePath().toString(), proxyProps);
            if (!Files.exists(wrapperPath) || !Files.readString(wrapperPath, StandardCharsets.UTF_8).equals(script)) {
                Files.writeString(wrapperPath, script, StandardCharsets.UTF_8);
            }
            if (!isWindows) {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE,
                        PosixFilePermission.GROUP_READ,
                        PosixFilePermission.GROUP_EXECUTE,
                        PosixFilePermission.OTHERS_READ,
                        PosixFilePermission.OTHERS_EXECUTE
                );
                Files.setPosixFilePermissions(wrapperPath, perms);
            }
        } catch (IOException e) {
            throw new GradleException("Failed to write ForgeGradle 7 Mavenizer proxy wrapper: " + wrapperPath, e);
        }

        return new JavaLauncher() {
            @Override
            public @NotNull RegularFile getExecutablePath() {
                return wrapperFile;
            }

            @Override
            public @NotNull JavaInstallationMetadata getMetadata() {
                return real.getMetadata();
            }
        };
    }

    private static void ensureAgentJar(Path agentJarPath) throws IOException {
        Path buildSrcCode;
        Path asmJar;
        try {
            buildSrcCode = Paths.get(MavenizerProxyAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            asmJar = Paths.get(ClassReader.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IOException("Failed to locate buildSrc/ASM jars for ForgeGradle 7 proxy agent", e);
        }

        if (Files.exists(agentJarPath)) {
            long agentMtime = Files.getLastModifiedTime(agentJarPath).toMillis();
            long buildSrcMtime = Files.getLastModifiedTime(buildSrcCode).toMillis();
            if (agentMtime >= buildSrcMtime) {
                return;
            }
        }

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("Premain-Class", MavenizerProxyAgent.class.getName());

        Set<String> written = new HashSet<>();
        Path tempJar = agentJarPath.resolveSibling(agentJarPath.getFileName() + ".tmp");
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(tempJar), manifest)) {
            copyMatchingEntries(buildSrcCode, "dev/vfyjxf/gradle/MavenizerProxyAgent", jos, written);
            copyMatchingEntries(asmJar, "org/objectweb/asm/", jos, written);
        } catch (Exception e) {
            Files.deleteIfExists(tempJar);
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException("Failed to package ForgeGradle 7 Mavenizer proxy agent JAR", e);
        }
        Files.move(tempJar, agentJarPath, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void copyMatchingEntries(Path source, String prefix, JarOutputStream jos, Set<String> written)
            throws IOException {
        if (Files.isDirectory(source)) {
            try (var stream = Files.walk(source)) {
                for (Path file : stream.filter(Files::isRegularFile).toList()) {
                    String entryName = source.relativize(file).toString().replace('\\', '/');
                    if (entryName.startsWith(prefix) && entryName.endsWith(".class") && written.add(entryName)) {
                        jos.putNextEntry(new JarEntry(entryName));
                        Files.copy(file, jos);
                        jos.closeEntry();
                    }
                }
            }
        } else {
            try (JarFile jar = new JarFile(source.toFile())) {
                var entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (!entry.isDirectory() && name.startsWith(prefix) && name.endsWith(".class") && written.add(name)) {
                        jos.putNextEntry(new JarEntry(name));
                        try (InputStream is = jar.getInputStream(entry)) {
                            is.transferTo(jos);
                        }
                        jos.closeEntry();
                    }
                }
            }
        }
    }

    private static String buildUnixWrapper(String realExecutable, String agentJar, Map<String, String> props) {
        StringBuilder sb = new StringBuilder();
        sb.append("#!/bin/sh\n");
        sb.append("exec ").append(shellQuote(realExecutable));
        sb.append(' ').append(shellQuote("-javaagent:" + agentJar));
        for (Map.Entry<String, String> entry : props.entrySet()) {
            sb.append(' ').append(shellQuote("-D" + entry.getKey() + "=" + entry.getValue()));
        }
        sb.append(" \"$@\"\n");
        return sb.toString();
    }

    private static String buildWindowsWrapper(String realExecutable, String agentJar, Map<String, String> props) {
        StringBuilder sb = new StringBuilder();
        sb.append("@echo off\r\n");
        sb.append('"').append(realExecutable).append('"');
        sb.append(" \"-javaagent:").append(escapeBatchValue(agentJar)).append('"');
        for (Map.Entry<String, String> entry : props.entrySet()) {
            sb.append(" \"-D").append(entry.getKey()).append('=').append(escapeBatchValue(entry.getValue())).append('"');
        }
        sb.append(" %*\r\n");
        return sb.toString();
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static String escapeBatchValue(String value) {
        return value.replace("%", "%%").replace("\"", "\\\"");
    }

    private static Map<String, String> collectProxyProperties() {
        Map<String, String> props = new LinkedHashMap<>();

        for (String key : FORWARDED_PROPERTIES) {
            String value = System.getProperty(key);
            if (value != null && !value.isEmpty()) {
                props.put(key, value);
            }
        }

        Map<String, String> env = System.getenv();
        applyProxyFromEnv(props, firstNonEmpty(env, "HTTP_PROXY", "http_proxy", "ALL_PROXY", "all_proxy"), "http");
        applyProxyFromEnv(props, firstNonEmpty(env, "HTTPS_PROXY", "https_proxy", "ALL_PROXY", "all_proxy"), "https");

        String noProxy = firstNonEmpty(env, "NO_PROXY", "no_proxy");
        if (noProxy != null && !props.containsKey("http.nonProxyHosts")) {
            StringBuilder converted = new StringBuilder();
            for (String raw : noProxy.split(",")) {
                String entry = raw.trim();
                if (entry.isEmpty()) continue;
                if (converted.length() > 0) converted.append('|');
                converted.append(entry.startsWith(".") ? "*" + entry : entry);
            }
            if (converted.length() > 0) {
                props.put("http.nonProxyHosts", converted.toString());
            }
        }

        boolean hasExplicitProxy = props.containsKey("http.proxyHost")
                || props.containsKey("https.proxyHost")
                || props.containsKey("socksProxyHost");
        if (!hasExplicitProxy && !props.containsKey("java.net.useSystemProxies")) {
            props.put("java.net.useSystemProxies", "true");
        }

        props.putIfAbsent("sun.net.client.defaultConnectTimeout", "120000");
        props.putIfAbsent("sun.net.client.defaultReadTimeout", "300000");

        return props;
    }

    private static void applyProxyFromEnv(Map<String, String> props, String rawUrl, String scheme) {
        if (rawUrl == null || rawUrl.isEmpty()) return;
        try {
            String normalized = rawUrl.contains("://") ? rawUrl : "http://" + rawUrl;
            URI uri = URI.create(normalized);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) return;
            String uriScheme = uri.getScheme() == null ? "http" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (uriScheme.startsWith("socks")) {
                if (!props.containsKey("socksProxyHost")) {
                    props.put("socksProxyHost", host);
                    if (uri.getPort() > 0) {
                        props.put("socksProxyPort", Integer.toString(uri.getPort()));
                    }
                }
            } else {
                String hostKey = scheme + ".proxyHost";
                String portKey = scheme + ".proxyPort";
                if (!props.containsKey(hostKey)) {
                    props.put(hostKey, host);
                    int port = uri.getPort() > 0 ? uri.getPort() : ("https".equals(uriScheme) ? 443 : 80);
                    props.put(portKey, Integer.toString(port));
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static String firstNonEmpty(Map<String, String> env, String... keys) {
        for (String key : keys) {
            String value = env.get(key);
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return null;
    }
}
