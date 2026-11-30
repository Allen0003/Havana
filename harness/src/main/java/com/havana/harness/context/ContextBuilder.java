
package com.havana.harness.context;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

//1. steeringDirectory：告訴 ContextBuilder Steering 放在哪裡。
//2. Files.list()：列出 Steering 資料夾裡的檔案。
//3. Files.readString()：讀取 Markdown 內容。

public class ContextBuilder {

    private final Path steeringDirectory;
    private final Path tasksFile;

    public ContextBuilder(Path steeringDirectory) {
        this.steeringDirectory = steeringDirectory;
        this.tasksFile = steeringDirectory
                .getParent()
                .getParent()
                .resolve("docs")
                .resolve("tasks.md");
    }

    /**
     * 讀取 Steering 規範，並附上整份 docs/tasks.md。
     *
     * <p>適合需要完整任務清單的場景（例如全局規劃）。
     * 若只分析特定 Milestone，請改用 {@link #buildSteeringOnly()}，
     * 再搭配 {@link com.havana.harness.analyzer.MilestoneExtractor} 擷取指定任務，
     * 避免把無關的 Milestone 一起送給 Gemini。
     */
    public String buildContext() throws IOException {

        if (!Files.isDirectory(steeringDirectory)) {
            throw new IllegalStateException(
                    "Steering directory not found: " + steeringDirectory
            );
        }

        String steering = readSteering();
        String tasks = readTasks();

        return """
                ===== 專案開發規範 (Steering) =====
                %s

                ===== 專案開發任務 (Tasks) =====
                %s
                """.formatted(steering, tasks);
    }

    /**
     * 只讀取 Steering 規範，不讀取 docs/tasks.md。
     *
     * <p>供 {@link com.havana.harness.HarnessRunner} 使用：
     * 分析特定 Milestone 時，任務內容由
     * {@link com.havana.harness.analyzer.MilestoneExtractor} 單獨擷取並組合，
     * 確保傳給 Gemini 的 prompt 只包含目標 Milestone，不含其他 Milestone。
     */
    public String buildSteeringOnly() throws IOException {

        if (!Files.isDirectory(steeringDirectory)) {
            throw new IllegalStateException(
                    "Steering directory not found: " + steeringDirectory
            );
        }

        String steering = readSteering();

        return """
                ===== 專案開發規範 (Steering) =====
                %s
                """.formatted(steering);
    }

    private String readSteering() throws IOException {

        try (Stream<Path> files = Files.list(steeringDirectory)) {

            return files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".md"))
                    .sorted(Comparator.comparing(Path::toString))
                    .map(this::readFile)
                    .collect(Collectors.joining("\n\n"));
        }
    }

    private String readTasks() throws IOException {

        if (!Files.isRegularFile(tasksFile)) {
            throw new IllegalStateException(
                    "Tasks file not found: " + tasksFile
            );
        }

        return Files.readString(tasksFile);
    }

    private String readFile(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new RuntimeException(
                    "Failed to read: " + path, e
            );
        }
    }
}
