package dev.vfyjxf.gradle;

import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.FileTree;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Gradle task enforcing {@link FqnLint} across Java source files in a project.
 */
public abstract class CheckFqnTask extends DefaultTask {

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public FileTree getSourceFiles() {
        return getProject().fileTree("src", spec -> spec.include("**/*.java"));
    }

    @TaskAction
    public void run() throws IOException {
        Path root = getProject().getRootDir().toPath();
        List<String> failures = new ArrayList<>();
        for (File file : getSourceFiles().getFiles()) {
            String raw = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            List<String> violations = FqnLint.findViolations(raw);
            if (!violations.isEmpty()) {
                Path rel = root.relativize(file.toPath());
                for (String v : violations) {
                    failures.add(rel + ": " + v);
                }
            }
        }
        if (!failures.isEmpty()) {
            throw new GradleException(
                    "Fully qualified class references must be imports ("
                            + failures.size()
                            + " violation(s)):\n  "
                            + String.join("\n  ", failures));
        }
    }
}
