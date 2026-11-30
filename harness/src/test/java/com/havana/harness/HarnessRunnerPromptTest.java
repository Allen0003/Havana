package com.havana.harness;

import com.havana.harness.analyzer.MilestoneExtractor;
import com.havana.harness.context.ContextBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 驗證 HarnessRunner 的 prompt 組合邏輯：
 * 分析指定 Milestone 時，送給 Gemini 的任務內容只能包含該 Milestone，
 * 不可包含整份 tasks.md 的其他 Milestone。
 *
 * <p>本測試不呼叫真實 Gemini API，直接驗證
 * {@link ContextBuilder#buildSteeringOnly()} 與
 * {@link MilestoneExtractor#extract(String)} 的組合結果。
 */
class HarnessRunnerPromptTest {

    @TempDir
    Path tempDir;

    // ── 模擬 tasks.md（含 M0～M4 全部 Milestone） ────────────────────────────

    private static final String FULL_TASKS_MD = """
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
            | M1-3 | 實作 generateTileSet() |

            ---

            ## Milestone 2 — REST API 與房間管理

            | # | 任務 |
            |---|------|
            | M2-1 | 實作 MatchmakingService |

            ---

            ## Milestone 3 — WebSocket 即時對戰

            | # | 任務 |
            |---|------|
            | M3-1 | 實作 GameWebSocketController |

            ---

            ## Milestone 3.5 — 單人遊戲與 AI 對手擴充

            | # | 任務 |
            |---|------|
            | M3.5-1 | 實作 AiPlayerService |

            ---

            ## Milestone 4 — 收尾、測試與優化

            | # | 任務 |
            |---|------|
            | M4-1 | 後端整合測試 |
            """;

    // ── 建立模擬 Havana 目錄結構 ──────────────────────────────────────────────

    private Path setupProjectStructure(String steeringContent) throws Exception {
        // .kiro/steering/project.md
        Path steeringDir = tempDir.resolve(".kiro").resolve("steering");
        Files.createDirectories(steeringDir);
        Files.writeString(steeringDir.resolve("project.md"), steeringContent);

        // docs/tasks.md（含所有 Milestone）
        Path docsDir = tempDir.resolve("docs");
        Files.createDirectories(docsDir);
        Files.writeString(docsDir.resolve("tasks.md"), FULL_TASKS_MD);

        return steeringDir;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 核心測試：prompt 內容驗證
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void whenAnalyzingM1_promptShouldContainOnlyM1Tasks() throws Exception {
        // Arrange
        Path steeringDir = setupProjectStructure("# Havana Steering Rules");
        Path tasksFile   = tempDir.resolve("docs").resolve("tasks.md");

        ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
        MilestoneExtractor extractor  = new MilestoneExtractor(tasksFile);

        // Act：模擬 HarnessRunner 的 prompt 組合邏輯
        String steering = contextBuilder.buildSteeringOnly();
        String tasks    = extractor.extract("M1");
        String prompt   = steering + "\n\n" + tasks;

        // Assert：只含 M1
        assertThat(prompt)
                .contains("M1-1")
                .contains("M1-2")
                .contains("M1-3")
                .contains("Tile record");

        // Assert：不含其他所有 Milestone
        assertThat(prompt)
                .doesNotContain("Milestone 0")
                .doesNotContain("M0-1")
                .doesNotContain("M0-2")
                .doesNotContain("Milestone 2")
                .doesNotContain("M2-1")
                .doesNotContain("Milestone 3")
                .doesNotContain("M3-1")
                .doesNotContain("Milestone 3.5")
                .doesNotContain("M3.5-1")
                .doesNotContain("Milestone 4")
                .doesNotContain("M4-1");

        // Assert：不含整份 tasks.md 的區段標頭
        assertThat(prompt).doesNotContain("專案開發任務 (Tasks)");
    }

    @Test
    void whenAnalyzingM35_promptShouldContainOnlyM35Tasks() throws Exception {
        // Arrange
        Path steeringDir = setupProjectStructure("# Steering");
        Path tasksFile   = tempDir.resolve("docs").resolve("tasks.md");

        ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
        MilestoneExtractor extractor  = new MilestoneExtractor(tasksFile);

        // Act
        String steering = contextBuilder.buildSteeringOnly();
        String tasks    = extractor.extract("M3.5");
        String prompt   = steering + "\n\n" + tasks;

        // Assert：只含 M3.5
        assertThat(prompt)
                .contains("Milestone 3.5")
                .contains("M3.5-1")
                .contains("AiPlayerService");

        // Assert：不含其他 Milestone
        assertThat(prompt)
                .doesNotContain("Milestone 0")
                .doesNotContain("Milestone 1")
                .doesNotContain("Milestone 2")
                .doesNotContain("Milestone 4")
                .doesNotContain("M1-1")
                .doesNotContain("M4-1");
    }

    @Test
    void whenAnalyzingM0_promptShouldContainOnlyM0Tasks() throws Exception {
        // Arrange
        Path steeringDir = setupProjectStructure("# Steering");
        Path tasksFile   = tempDir.resolve("docs").resolve("tasks.md");

        ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
        MilestoneExtractor extractor  = new MilestoneExtractor(tasksFile);

        // Act
        String steering = contextBuilder.buildSteeringOnly();
        String tasks    = extractor.extract("M0");
        String prompt   = steering + "\n\n" + tasks;

        // Assert：只含 M0
        assertThat(prompt)
                .contains("Milestone 0")
                .contains("M0-1")
                .contains("M0-2");

        // Assert：不含後續 Milestone
        assertThat(prompt)
                .doesNotContain("Milestone 1")
                .doesNotContain("Milestone 2")
                .doesNotContain("M1-1")
                .doesNotContain("M2-1");
    }

    @Test
    void steeringContentShouldAlwaysBePresent() throws Exception {
        // Arrange：確認不論分析哪個 Milestone，Steering 規範都在
        Path steeringDir = setupProjectStructure("# 專案規範：禁止在 Controller 寫業務邏輯");
        Path tasksFile   = tempDir.resolve("docs").resolve("tasks.md");

        ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
        MilestoneExtractor extractor  = new MilestoneExtractor(tasksFile);

        // Act
        String steering = contextBuilder.buildSteeringOnly();
        String tasks    = extractor.extract("M2");
        String prompt   = steering + "\n\n" + tasks;

        // Assert：Steering 規範存在
        assertThat(prompt)
                .contains("禁止在 Controller 寫業務邏輯")
                .contains("專案開發規範 (Steering)");

        // Assert：只有 M2 任務
        assertThat(prompt)
                .contains("M2-1")
                .doesNotContain("M1-1")
                .doesNotContain("M3-1");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 對照測試：證明舊的 buildContext() 會造成問題
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void oldBuildContext_wouldLeakOtherMilestonesIntoPrompt() throws Exception {
        // Arrange
        Path steeringDir = setupProjectStructure("# Steering");
        Path tasksFile   = tempDir.resolve("docs").resolve("tasks.md");

        ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
        MilestoneExtractor extractor  = new MilestoneExtractor(tasksFile);

        // Act：模擬「舊的錯誤邏輯」（buildContext 含整份 tasks.md）
        String oldContext = contextBuilder.buildContext();      // 包含整份 tasks.md
        String tasks      = extractor.extract("M1");            // 只擷取 M1
        String badPrompt  = oldContext + "\n\n" + tasks;        // 這就是問題所在

        // Assert：舊邏輯會把所有 Milestone 都送給 Gemini（這是 bug）
        assertThat(badPrompt)
                .contains("M0-1")   // 不應出現的 M0 卻存在
                .contains("M2-1")   // 不應出現的 M2 卻存在
                .contains("M3-1")   // 不應出現的 M3 卻存在
                .contains("M4-1");  // 不應出現的 M4 卻存在

        // 新邏輯（buildSteeringOnly）修正了這個問題
        String newSteering = contextBuilder.buildSteeringOnly();
        String goodPrompt  = newSteering + "\n\n" + tasks;

        assertThat(goodPrompt)
                .doesNotContain("M0-1")
                .doesNotContain("M2-1")
                .doesNotContain("M3-1")
                .doesNotContain("M4-1")
                .contains("M1-1");
    }
}
