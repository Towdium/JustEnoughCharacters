package dev.vfyjxf.gradle;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Generates {@code META-INF/coremods.json} from discovered {@code coremods/**&#47;*_transformer.js} scripts.
 */
public abstract class GenerateCoremodsJsonTask extends DefaultTask {

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getCoremodScripts();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void generate() throws IOException {
        Map<String, String> entries = new TreeMap<>();

        List<File> sortedScripts = getCoremodScripts().getFiles().stream()
                .filter(File::isFile)
                .sorted(Comparator.comparing(GenerateCoremodsJsonTask::normalizePath))
                .toList();

        for (File script : sortedScripts) {
            String absolutePath = normalizePath(script);
            int coremodsIndex = absolutePath.lastIndexOf("/coremods/");
            if (coremodsIndex < 0) {
                throw new GradleException("CoreMod script is not inside a coremods directory: " + script);
            }
            String resourcePath = absolutePath.substring(coremodsIndex + 1);
            String fileName = script.getName();
            String identifier = fileName.substring(0, fileName.length() - ".js".length());

            String previous = entries.putIfAbsent(identifier, resourcePath);
            if (previous != null && !previous.equals(resourcePath)) {
                throw new GradleException(
                        "Duplicate CoreMod identifier '" + identifier + "': '" + previous + "' and '" + resourcePath + "'");
            }
        }

        JsonObject json = new JsonObject();
        entries.forEach(json::addProperty);

        File output = getOutputFile().get().getAsFile();
        Files.createDirectories(output.toPath().getParent());
        String content = new GsonBuilder().setPrettyPrinting().create().toJson(json);
        Files.writeString(output.toPath(), content + System.lineSeparator(), StandardCharsets.UTF_8);
    }

    private static String normalizePath(File file) {
        return file.getAbsolutePath().replace(File.separatorChar, '/');
    }
}
