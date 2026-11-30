package com.havana.harness.context;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContextBuilderTest {

    @TempDir
    Path tempDir;

    // ── 輔助方法 ──────────────────────────────────────────────────────────────

    /**
     * 建立含有 Steering 和 tasks.md 的模擬目錄結構。
     * steeringDir 位於 tempDir/.kiro/steering/，
     * tasksFile  位於 tempDir/docs/tasks.md。
     */
    private Path createFullStructure(String steeringContent, String tasksContent)
            throws Exception {

        Path steeringDir = tempDir.resolve(".kiro").resolve("steering");
        Files.createDirectories(steeringDir);
        Files.writeString(steeringDir.resolve("project.md"), steeringContent);

        Path docsDir = tempDir.resolve("docs");
        Files.createDirectories(docsDir);
        Files.writeString(docsDir.resolve("tasks.md"), tasksContent);

        return steeringDir;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 原有測試：buildContext()
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldReadSteeringFilesAndTasks() throws Exception {

        // Arrange：建立模擬 Havana 專案的目錄結構
        Path steeringDir = tempDir.resolve(".kiro").resolve("steering");
        Files.createDirectories(steeringDir);

        Path docsDir = tempDir.resolve("docs");
        Files.createDirectories(docsDir);

        Files.writeString(
                steeringDir.resolve("project.md"),
                "# Havana Project Rules"
        );

        Files.writeString(
                docsDir.resolve("tasks.md"),
                "# Havana Development Tasks"
        );

        // Act
        ContextBuilder builder = new ContextBuilder(steeringDir);
        String context = builder.buildContext();

        // Assert
        assertThat(context)
                .contains("Havana Project Rules")
                .contains("Havana Development Tasks");
    }

    @Test
    void shouldReadRealHavanaSteering() throws Exception {

        Path steeringPath = Path.of("..", ".kiro", "steering")
                .toAbsolutePath()
                .normalize();

        ContextBuilder builder = new ContextBuilder(steeringPath);

        String context = builder.buildContext();

        assertThat(context)
                .isNotBlank()
                .contains("Havana")
                .contains("專案開發任務");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 新增測試：buildSteeringOnly()
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void buildSteeringOnly_shouldContainSteering() throws Exception {
        // Arrange
        Path steeringDir = createFullStructure(
                "# Havana Project Rules\n\n規範內容",
                "## Milestone 1\n\nM1 任務"
        );

        // Act
        ContextBuilder builder = new ContextBuilder(steeringDir);
        String result = builder.buildSteeringOnly();

        // Assert：Steering 內容必須存在
        assertThat(result)
                .contains("Havana Project Rules")
                .contains("規範內容")
                .contains("專案開發規範 (Steering)");
    }

    @Test
    void buildSteeringOnly_shouldNotContainTasksMd() throws Exception {
        // Arrange：tasks.md 中含有多個 Milestone
        String tasks = """
                ## Milestone 0 — 骨架
                | M0-1 | 建立專案 |

                ## Milestone 1 — 引擎
                | M1-1 | 實作 Tile |

                ## Milestone 2 — REST API
                | M2-1 | 實作 MatchmakingService |
                """;

        Path steeringDir = createFullStructure("# Steering", tasks);

        // Act
        ContextBuilder builder = new ContextBuilder(steeringDir);
        String result = builder.buildSteeringOnly();

        // Assert：tasks.md 的所有 Milestone 都不應出現
        assertThat(result)
                .doesNotContain("Milestone 0")
                .doesNotContain("Milestone 1")
                .doesNotContain("Milestone 2")
                .doesNotContain("M0-1")
                .doesNotContain("M1-1")
                .doesNotContain("M2-1")
                .doesNotContain("專案開發任務 (Tasks)");
    }

    @Test
    void buildSteeringOnly_shouldNotContainTasksMdSectionHeader() throws Exception {
        // Arrange
        Path steeringDir = createFullStructure("# Steering", "# Tasks");

        // Act
        ContextBuilder builder = new ContextBuilder(steeringDir);
        String result = builder.buildSteeringOnly();

        // Assert：tasks 區段標頭本身也不應出現
        assertThat(result).doesNotContain("專案開發任務 (Tasks)");
    }

    @Test
    void buildSteeringOnly_shouldThrowWhenSteeringDirectoryMissing() {
        // Arrange：指向不存在的 steering 目錄
        Path nonExistent = tempDir.resolve(".kiro").resolve("steering");

        // Act + Assert
        ContextBuilder builder = new ContextBuilder(nonExistent);
        assertThatThrownBy(builder::buildSteeringOnly)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Steering directory not found");
    }

    @Test
    void buildSteeringOnly_shouldReadMultipleSteeringFiles() throws Exception {
        // Arrange：steering 目錄含多個 .md 檔
        Path steeringDir = tempDir.resolve(".kiro").resolve("steering");
        Files.createDirectories(steeringDir);
        Path docsDir = tempDir.resolve("docs");
        Files.createDirectories(docsDir);
        Files.writeString(docsDir.resolve("tasks.md"), "## Tasks");

        Files.writeString(steeringDir.resolve("project.md"), "# Project Rules");
        Files.writeString(steeringDir.resolve("security.md"), "# Security Rules");

        // Act
        ContextBuilder builder = new ContextBuilder(steeringDir);
        String result = builder.buildSteeringOnly();

        // Assert：兩份 steering 都要包含
        assertThat(result)
                .contains("Project Rules")
                .contains("Security Rules");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 確認 buildContext() 與 buildSteeringOnly() 的差異
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void buildContext_includesTasks_butBuildSteeringOnly_doesNot() throws Exception {
        // Arrange
        Path steeringDir = createFullStructure(
                "# Steering Content",
                "## Milestone 1\n\nM1-1 任務"
        );
        ContextBuilder builder = new ContextBuilder(steeringDir);

        // Act
        String withTasks    = builder.buildContext();
        String withoutTasks = builder.buildSteeringOnly();

        // Assert
        assertThat(withTasks).contains("M1-1 任務");
        assertThat(withoutTasks).doesNotContain("M1-1 任務");
        // 兩者都含 Steering
        assertThat(withTasks).contains("Steering Content");
        assertThat(withoutTasks).contains("Steering Content");
    }
}

