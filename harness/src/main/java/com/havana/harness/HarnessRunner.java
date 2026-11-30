package com.havana.harness;

import com.havana.harness.ai.GeminiClient;
import com.havana.harness.analyzer.MilestoneExtractor;
import com.havana.harness.analyzer.ProjectScanner;
import com.havana.harness.analyzer.TaskAnalyzer;
import com.havana.harness.context.ContextBuilder;
import com.havana.harness.planner.PlannerService;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Harness 命令列執行入口。
 *
 * <p>支援兩個子命令：
 * <ul>
 *   <li>{@code analyze <MILESTONE>}（預設）— 分析指定 Milestone 的完成狀態</li>
 *   <li>{@code plan <MILESTONE>} — 分析完成狀態後，對未完成任務產生具體修改計畫</li>
 * </ul>
 *
 * <p>執行方式（在 harness/ 目錄下）：
 * <pre>
 *   # 分析模式（只分析，不產生計畫）
 *   mvn exec:java -Dexec.args="M1"
 *   mvn exec:java -Dexec.args="analyze M1"
 *
 *   # 計畫模式（分析 + 產生修改計畫）
 *   mvn exec:java -Dexec.args="plan M1"
 *   mvn exec:java -Dexec.args="plan M3.5"
 * </pre>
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

    // 子命令常數
    private static final String CMD_ANALYZE = "analyze";
    private static final String CMD_PLAN    = "plan";

    public static void main(String[] args) {

        // ── 1. 解析命令列參數 ────────────────────────────────────────────────
        if (args == null || args.length == 0) {
            printUsage();
            System.exit(0);
        }

        // 解析子命令與 Milestone
        // 支援格式：
        //   "M1"          → analyze M1（向後相容）
        //   "analyze M1"  → analyze M1
        //   "plan M1"     → plan M1
        String command;
        String milestone;

        if (args.length == 1) {
            String arg = args[0].trim();
            if (arg.isBlank()) {
                printUsage();
                System.exit(0);
            }
            // 單一參數：舊格式 "M1"，預設為 analyze
            command   = CMD_ANALYZE;
            milestone = arg;
        } else {
            // 兩個參數：子命令 + Milestone
            command = args[0].trim().toLowerCase();

            // 同時支援 --plan 和 plan
            if (command.startsWith("--")) {
                command = command.substring(2);
            }

            milestone = args[1].trim();
        }

        // 驗證子命令
        if (!CMD_ANALYZE.equals(command) && !CMD_PLAN.equals(command)) {
            System.err.println("未知的子命令：" + command);
            System.err.println("支援的子命令：analyze、plan");
            printUsage();
            System.exit(1);
        }

        System.out.println("=".repeat(60));
        System.out.println("  Havana Harness Runner");
        System.out.println("  Command  : " + command);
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

            // ── 6. 依子命令執行對應流程 ───────────────────────────────────────
            if (CMD_ANALYZE.equals(command)) {
                runAnalyze(steering, tasks, sourceCode, milestone);
            } else {
                runPlan(steering, tasks, sourceCode, milestone, contextBuilder);
            }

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

    // ── analyze 子命令：只分析，不產生修改計畫 ────────────────────────────────

    /**
     * 分析指定 Milestone 的任務完成狀態，印出 Gemini 分析報告。
     * 此模式不產生修改計畫，不呼叫 Kiro 修改任何檔案。
     */
    private static void runAnalyze(
            String steering,
            String tasks,
            String sourceCode,
            String milestone) throws Exception {

        System.out.println("正在呼叫 Gemini 分析（analyze 模式）...");
        System.out.println("（這可能需要 30 秒至 2 分鐘，請耐心等待）");
        System.out.println();

        GeminiClient geminiClient = new GeminiClient();

        // 組合「Steering only」+ 指定 Milestone 任務，傳給 TaskAnalyzer。
        // 刻意不使用 buildContext()，確保整份 tasks.md 不會混入 prompt。
        String tasksWithSteering = steering + "\n\n" + tasks;
        TaskAnalyzer analyzer = new TaskAnalyzer(geminiClient);
        String report = analyzer.analyze(tasksWithSteering, sourceCode);

        System.out.println("=".repeat(60));
        System.out.println("  分析報告 — Milestone " + milestone);
        System.out.println("=".repeat(60));
        System.out.println();
        System.out.println(report);
        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("  分析完成");
        System.out.println("=".repeat(60));
    }

    // ── plan 子命令：分析 + 對未完成任務產生修改計畫 ──────────────────────────

    /**
     * 執行完整的「分析 → 過濾 → 修改計畫」三階段流程，輸出 Markdown 報告。
     * <p>
     * 已完成（COMPLETED）的任務不會出現在修改計畫中。
     * 需人工確認（NEEDS_REVIEW）的任務標記後由人工決定，不自動納入計畫。
     * 本模式只產生計畫，不呼叫 Kiro、不修改任何 Havana 原始碼。
     */
    private static void runPlan(
            String steering,
            String tasks,
            String sourceCode,
            String milestone,
            ContextBuilder contextBuilder) throws Exception {

        System.out.println("正在執行完整 plan 流程（analyze + 修改計畫）...");
        System.out.println("（此流程會呼叫 Gemini 兩次，可能需要 1～4 分鐘）");
        System.out.println();

        // PlannerService 內部需要 ContextBuilder（供 plan() 方法使用）
        // planChanges() 則直接接受 steering/tasks/sourceCode，不重複讀檔
        PlannerService plannerService = new PlannerService(contextBuilder);

        System.out.println("  [plan 1/2] 分析任務完成度...");
        String report = plannerService.planChanges(steering, tasks, sourceCode);

        System.out.println("  [plan 2/2] 修改計畫產生完成");
        System.out.println();

        System.out.println("=".repeat(60));
        System.out.println("  修改計畫報告 — Milestone " + milestone);
        System.out.println("=".repeat(60));
        System.out.println();
        System.out.println(report);
        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("  計畫產生完成（尚未修改任何程式碼）");
        System.out.println("=".repeat(60));
    }

    // ── 使用說明 ──────────────────────────────────────────────────────────────

    /**
     * 顯示使用說明。
     * 未提供參數，或參數格式錯誤時呼叫。
     */
    private static void printUsage() {
        System.out.println();
        System.out.println("Havana Harness Runner — 使用說明");
        System.out.println("=".repeat(60));
        System.out.println();
        System.out.println("用途：分析 Havana 專案中指定 Milestone 的完成狀態，");
        System.out.println("      並選擇性地對未完成任務產生修改計畫");
        System.out.println();
        System.out.println("執行方式（請在 harness/ 目錄下執行）：");
        System.out.println();
        System.out.println("  # 分析模式（只分析完成狀態）");
        System.out.println("  mvn exec:java -Dexec.args=\"<MILESTONE>\"");
        System.out.println("  mvn exec:java -Dexec.args=\"analyze <MILESTONE>\"");
        System.out.println();
        System.out.println("  # 計畫模式（分析 + 產生未完成任務的修改計畫）");
        System.out.println("  mvn exec:java -Dexec.args=\"plan <MILESTONE>\"");
        System.out.println();
        System.out.println("可用的 Milestone：");
        for (String m : VALID_MILESTONES) {
            System.out.println("  " + m);
        }
        System.out.println();
        System.out.println("範例：");
        System.out.println("  mvn exec:java -Dexec.args=\"M1\"");
        System.out.println("  mvn exec:java -Dexec.args=\"analyze M3.5\"");
        System.out.println("  mvn exec:java -Dexec.args=\"plan M2\"");
        System.out.println();
        System.out.println("注意：");
        System.out.println("  - 必須在 harness/ 目錄下執行");
        System.out.println("  - 需要在 harness/ 目錄下有有效的 gemini.properties");
        System.out.println("  - plan 模式只產生計畫，不會修改任何程式碼");
        System.out.println("  - Havana 專案根目錄應在 harness/ 的上一層（../ ）");
        System.out.println();
    }
}
