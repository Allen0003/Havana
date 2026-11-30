package com.havana.harness;

import com.havana.harness.ai.GeminiClient;
import com.havana.harness.analyzer.MilestoneExtractor;
import com.havana.harness.analyzer.ProjectScanner;
import com.havana.harness.analyzer.TaskAnalyzer;
import com.havana.harness.context.ContextBuilder;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Harness 命令列執行入口。
 *
 * <p>用途：從 Terminal 針對特定 Milestone 執行 Havana 專案分析，
 * 而不需要透過 JUnit IntegrationTest。
 *
 * <p>執行方式（在 harness/ 目錄下）：
 * <pre>
 *   mvn exec:java -Dexec.mainClass="com.havana.harness.HarnessRunner" -Dexec.args="M1"
 *   mvn exec:java -Dexec.mainClass="com.havana.harness.HarnessRunner" -Dexec.args="M3.5"
 * </pre>
 *
 * <p>若未提供 Milestone 參數，顯示使用說明後結束，不會進行分析。
 *
 * <p>路徑假設（從 harness/ 目錄執行）：
 * <ul>
 *   <li>Havana 專案根目錄：{@code ../}（harness 的上層）</li>
 *   <li>Steering 目錄：{@code ../.kiro/steering/}</li>
 *   <li>tasks.md：{@code ../docs/tasks.md}</li>
 * </ul>
 */
public class HarnessRunner {

    // 有效的 Milestone 識別碼清單（供使用說明顯示）
    private static final String[] VALID_MILESTONES =
            {"M0", "M1", "M2", "M3", "M3.5", "M4"};

    public static void main(String[] args) {

        // ── 1. 解析命令列參數 ────────────────────────────────────────────────
        if (args == null || args.length == 0 || args[0].isBlank()) {
            printUsage();
            System.exit(0);
        }

        String milestone = args[0].trim();

        System.out.println("=".repeat(60));
        System.out.println("  Havana Harness Runner");
        System.out.println("  Milestone: " + milestone);
        System.out.println("=".repeat(60));
        System.out.println();

        try {
            // ── 2. 解析 Havana 專案根目錄（harness 的上層）────────────────────
            Path projectRoot = Path.of("..")
                    .toAbsolutePath()
                    .normalize();

            System.out.println("[1/4] 專案根目錄：" + projectRoot);

            // ── 3. 只取得 Steering 規範（不含整份 tasks.md）─────────────────
            // 使用 buildSteeringOnly()，避免把 M0～M4 全部任務一起送給 Gemini。
            // 任務內容改由 MilestoneExtractor 單獨擷取指定 Milestone。
            Path steeringDir = projectRoot.resolve(".kiro").resolve("steering");
            ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
            String steering = contextBuilder.buildSteeringOnly();

            System.out.println("[2/4] Steering 載入完成");

            // ── 4. 擷取指定 Milestone 的任務 ──────────────────────────────────
            Path tasksFile = projectRoot.resolve("docs").resolve("tasks.md");
            MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);
            String tasks = extractor.extract(milestone);

            System.out.println("[3/4] Milestone " + milestone + " 任務擷取完成");
            System.out.println();
            System.out.println("--- 任務內容預覽（前 500 字） ---");
            System.out.println(tasks.substring(0, Math.min(500, tasks.length())));
            System.out.println("...");
            System.out.println();

            // ── 5. 掃描 Havana 專案原始碼（使用 ProjectScanner）───────────────
            System.out.println("[4/4] 開始掃描專案原始碼...");
            ProjectScanner scanner = new ProjectScanner(projectRoot);
            String sourceCode = scanner.scan();

            System.out.println("    掃描完成，原始碼長度：" + sourceCode.length() + " 字元");
            System.out.println();

            // ── 6. 呼叫 Gemini 進行分析（使用 TaskAnalyzer）───────────────────
            System.out.println("正在呼叫 Gemini 分析...");
            System.out.println("（這可能需要 30 秒至 2 分鐘，請耐心等待）");
            System.out.println();

            GeminiClient geminiClient = new GeminiClient();

            // 組合「Steering only」+ 指定 Milestone 任務，傳給 TaskAnalyzer。
            // 刻意不使用 buildContext()，確保整份 tasks.md 不會混入 prompt。
            String tasksWithSteering = steering + "\n\n" + tasks;
            TaskAnalyzer analyzer = new TaskAnalyzer(geminiClient);
            String report = analyzer.analyze(tasksWithSteering, sourceCode);

            // ── 7. 印出分析報告 ────────────────────────────────────────────────
            System.out.println("=".repeat(60));
            System.out.println("  分析報告 — Milestone " + milestone);
            System.out.println("=".repeat(60));
            System.out.println();
            System.out.println(report);
            System.out.println();
            System.out.println("=".repeat(60));
            System.out.println("  分析完成");
            System.out.println("=".repeat(60));

        } catch (IllegalArgumentException e) {
            System.err.println();
            System.err.println("參數錯誤：" + e.getMessage());
            System.err.println();
            printUsage();
            System.exit(1);

        } catch (IllegalStateException e) {
            System.err.println();
            System.err.println("環境設定錯誤：" + e.getMessage());
            System.err.println("   請確認從 harness/ 目錄執行，且 Havana 專案結構正確。");
            System.exit(2);

        } catch (IOException e) {
            System.err.println();
            System.err.println("檔案讀取失敗：" + e.getMessage());
            System.exit(3);

        } catch (Exception e) {
            System.err.println();
            System.err.println("執行時發生未預期錯誤：" + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(4);
        }
    }

    /**
     * 顯示使用說明。
     * 未提供 Milestone 參數，或參數格式錯誤時呼叫。
     */
    private static void printUsage() {
        System.out.println();
        System.out.println("Havana Harness Runner — 使用說明");
        System.out.println("=".repeat(60));
        System.out.println();
        System.out.println("用途：分析 Havana 專案中指定 Milestone 的完成狀態");
        System.out.println();
        System.out.println("執行方式（請在 harness/ 目錄下執行）：");
        System.out.println();
        System.out.println("  mvn exec:java -Dexec.mainClass=\"com.havana.harness.HarnessRunner\" \\");
        System.out.println("               -Dexec.args=\"<MILESTONE>\"");
        System.out.println();
        System.out.println("可用的 Milestone：");
        for (String m : VALID_MILESTONES) {
            System.out.println("  " + m);
        }
        System.out.println();
        System.out.println("範例：");
        System.out.println("  mvn exec:java -Dexec.mainClass=\"com.havana.harness.HarnessRunner\" -Dexec.args=\"M1\"");
        System.out.println("  mvn exec:java -Dexec.mainClass=\"com.havana.harness.HarnessRunner\" -Dexec.args=\"M3.5\"");
        System.out.println();
        System.out.println("注意：");
        System.out.println("  - 必須在 harness/ 目錄下執行");
        System.out.println("  - 需要在 harness/ 目錄下有有效的 gemini.properties");
        System.out.println("  - Havana 專案根目錄應在 harness/ 的上一層（../ ）");
        System.out.println();
    }
}
