package com.havana.harness.analyzer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ProjectScanner {

    private final Path projectRoot;

    // 要掃描的檔案類型
    private static final Set<String> INCLUDED_EXTENSIONS = Set.of(
            ".java",
            ".ts",
            ".html",
            ".css",
            ".scss",
            ".json",
            ".xml",
            ".md"
    );

    // 不掃描這些目錄，避免讀取大量無關檔案
    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of(
            ".git",
            ".idea",
            "node_modules",
            "target",
            "dist",
            ".angular",
            "harness"
    );

    // 排除特定檔名（不論位於哪個目錄）
    private static final Set<String> EXCLUDED_FILENAMES = Set.of(
            "package-lock.json"
    );

    /**
     * Havana 專案根目錄的識別條件：
     * 必須同時包含 backend、frontend、docs 子目錄以及 spec.md 檔案。
     * 用來確保掃描範圍嚴格限定在 Havana 專案，不會掃描到外部目錄。
     */
    private static final Set<String> REQUIRED_SUBDIRECTORIES = Set.of(
            "backend",
            "frontend",
            "docs"
    );
    private static final String REQUIRED_FILE = "spec.md";

    public ProjectScanner(Path projectRoot) {
        this.projectRoot = projectRoot.toAbsolutePath().normalize();
    }

    public String scan() throws IOException {

        if (!Files.isDirectory(projectRoot)) {
            throw new IllegalStateException(
                    "Project root not found: " + projectRoot
            );
        }

        // 驗證這是 Havana 專案根目錄，防止掃描到其他專案
        validateHavanaProjectRoot();

        try (Stream<Path> files = Files.walk(projectRoot)) {

            return files
                    .filter(Files::isRegularFile)
                    .filter(this::isIncludedFile)
                    .sorted(Comparator.comparing(Path::toString))
                    .map(this::readFile)
                    .collect(Collectors.joining("\n\n"));
        }
    }

    /**
     * 確認 projectRoot 是 Havana 專案根目錄。
     * 條件：同時包含 backend/、frontend/、docs/ 子目錄，以及 spec.md 檔案。
     *
     * @throws IllegalStateException 若 projectRoot 不符合 Havana 專案結構
     */
    private void validateHavanaProjectRoot() {
        for (String subDir : REQUIRED_SUBDIRECTORIES) {
            Path required = projectRoot.resolve(subDir);
            if (!Files.isDirectory(required)) {
                throw new IllegalStateException(
                        "Not a valid Havana project root (missing directory '"
                                + subDir + "'): " + projectRoot
                );
            }
        }

        Path specFile = projectRoot.resolve(REQUIRED_FILE);
        if (!Files.isRegularFile(specFile)) {
            throw new IllegalStateException(
                    "Not a valid Havana project root (missing file '"
                            + REQUIRED_FILE + "'): " + projectRoot
            );
        }
    }

    private boolean isIncludedFile(Path path) {

        Path relativePath = projectRoot.relativize(path);

        // 排除指定目錄
        for (Path part : relativePath) {
            if (EXCLUDED_DIRECTORIES.contains(part.toString())) {
                return false;
            }
        }

        String fileName = path.getFileName().toString();

        // 排除特定檔名
        if (EXCLUDED_FILENAMES.contains(fileName)) {
            return false;
        }

        return INCLUDED_EXTENSIONS.stream()
                .anyMatch(fileName::endsWith);
    }

    private String readFile(Path path) {
        try {
            String relativePath = projectRoot
                    .relativize(path)
                    .toString();

            return "\n===== FILE: " + relativePath + " =====\n"
                    + Files.readString(path);

        } catch (IOException e) {
            throw new RuntimeException(
                    "Failed to read file: " + path, e
            );
        }
    }
}
