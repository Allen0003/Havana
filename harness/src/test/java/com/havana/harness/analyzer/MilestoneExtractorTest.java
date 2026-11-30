package com.havana.harness.analyzer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MilestoneExtractorTest {

    @TempDir
    Path tempDir;

    // ── 建立測試用 tasks.md ────────────────────────────────────────────────

    private Path createTasksFile(String content) throws Exception {
        Path file = tempDir.resolve("tasks.md");
        Files.writeString(file, content);
        return file;
    }

    private static final String SAMPLE_TASKS = """
            # Havana — 開發任務清單

            ---

            ## Milestone 0 — 專案骨架與基礎設定

            | # | 任務 |
            |---|------|
            | M0-1 | 建立 Spring Boot Maven 專案 |
            | M0-2 | 設定 WebSocketConfig |

            ---

            ## Milestone 1 — 領域模型與核心遊戲引擎

            | # | 任務 |
            |---|------|
            | M1-1 | 實作 Tile record |
            | M1-2 | 實作 Player、Board、GameRoom model |

            ---

            ## Milestone 3.5 — 單人遊戲與 AI 對手擴充

            | # | 任務 |
            |---|------|
            | M3.5-1 | 實作 AiPlayerService |
            | M3.5-2 | 新增 createSoloRoom |

            ---

            ## Milestone 4 — 收尾、測試與優化

            | # | 任務 |
            |---|------|
            | M4-1 | 後端整合測試 |
            """;

    // ─────────────────────────────────────────────────────────────────────────
    // 正常擷取測試
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldExtractMilestone0() throws Exception {
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        String result = extractor.extract("M0");

        assertThat(result)
                .contains("Milestone 0")
                .contains("M0-1")
                .contains("建立 Spring Boot Maven 專案")
                .contains("M0-2")
                .doesNotContain("Milestone 1")
                .doesNotContain("M1-1");
    }

    @Test
    void shouldExtractMilestone1() throws Exception {
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        String result = extractor.extract("M1");

        assertThat(result)
                .contains("Milestone 1")
                .contains("M1-1")
                .contains("Tile record")
                .contains("M1-2")
                // 不應包含前一個或下一個 Milestone
                .doesNotContain("Milestone 0")
                .doesNotContain("Milestone 3.5");
    }

    @Test
    void shouldExtractMilestone35WithDot() throws Exception {
        // M3.5 是帶小數點的特殊格式
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        String result = extractor.extract("M3.5");

        assertThat(result)
                .contains("Milestone 3.5")
                .contains("M3.5-1")
                .contains("AiPlayerService")
                .contains("M3.5-2")
                .contains("createSoloRoom")
                .doesNotContain("Milestone 4");
    }

    @Test
    void shouldExtractLastMilestone4() throws Exception {
        // 最後一個 Milestone 沒有下一個 ## 標題，應讀到檔案結尾
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        String result = extractor.extract("M4");

        assertThat(result)
                .contains("Milestone 4")
                .contains("M4-1")
                .contains("後端整合測試")
                .doesNotContain("Milestone 3.5");
    }

    @Test
    void shouldBeCaseInsensitiveForM() throws Exception {
        // 小寫 "m1" 應等同於 "M1"
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        String result = extractor.extract("m1");

        assertThat(result)
                .contains("Milestone 1")
                .contains("M1-1");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 錯誤處理測試
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldThrowWhenMilestoneNotFound() throws Exception {
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        // M99 不存在於 tasks.md 中
        assertThatThrownBy(() -> extractor.extract("M99"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("M99");
    }

    @Test
    void shouldThrowWhenMilestoneIsNull() throws Exception {
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        assertThatThrownBy(() -> extractor.extract(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldThrowWhenMilestoneIsBlank() throws Exception {
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        assertThatThrownBy(() -> extractor.extract("   "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldThrowWhenMilestoneHasNoMPrefix() throws Exception {
        Path tasksFile = createTasksFile(SAMPLE_TASKS);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        // 沒有 "M" 前綴，格式錯誤
        assertThatThrownBy(() -> extractor.extract("1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("格式錯誤");
    }

    @Test
    void shouldThrowWhenTasksFileNotFound() {
        Path nonExistent = tempDir.resolve("nonexistent.md");
        MilestoneExtractor extractor = new MilestoneExtractor(nonExistent);

        assertThatThrownBy(() -> extractor.extract("M1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Tasks file not found");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 邊界情況：只有一個 Milestone 的 tasks.md
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldExtractSingleMilestoneFile() throws Exception {
        String singleMilestone = """
                ## Milestone 2 — REST API 與房間管理

                | # | 任務 |
                |---|------|
                | M2-1 | 實作 MatchmakingService |
                """;

        Path tasksFile = createTasksFile(singleMilestone);
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);

        String result = extractor.extract("M2");

        assertThat(result)
                .contains("Milestone 2")
                .contains("M2-1")
                .contains("MatchmakingService");
    }
}
