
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
 * 負責：
 * 1. 解析命令列參數
 * 2. 判斷執行 analyze 或 plan
 * 3. 將 plan 流程交給 Orchestrator
 */
public class HarnessRunner {

    private static final String[] VALID_MILESTONES =
            {"M0", "M1", "M2", "M3", "M3.5", "M4", "M5"};

    private static final String CMD_ANALYZE = "analyze";
    private static final String CMD_PLAN = "plan";

    public static void main(String[] args) {

        if (args == null || args.length == 0) {
            printUsage();
            return;
        }

        String command;
        String milestone;

        // 支援：
        // M1
        // analyze M1
        // plan M1
        if (args.length == 1) {
            command = CMD_ANALYZE;
            milestone = args[0].trim();
        } else if (args.length == 2) {
            command = args[0].trim().toLowerCase();

            if (command.startsWith("--")) {
                command = command.substring(2);
            }

            milestone = args[1].trim();
        } else {
            printUsage();
            return;
        }

        if (milestone.isBlank()) {
            printUsage();
            return;
        }

        if (!CMD_ANALYZE.equals(command)
                && !CMD_PLAN.equals(command)) {
            System.err.println("未知的子命令：" + command);
            printUsage();
            return;
        }

        System.out.println("=".repeat(60));
        System.out.println("  Havana Harness Runner");
        System.out.println("  Command  : " + command);
        System.out.println("  Milestone: " + milestone);
        System.out.println("=".repeat(60));
        System.out.println();

        try {
            // 假設從 harness/ 目錄執行
            Path projectRoot = Path.of("..")
                    .toAbsolutePath()
                    .normalize();

            System.out.println("專案根目錄：" + projectRoot);
            System.out.println();

            if (CMD_ANALYZE.equals(command)) {
                runAnalyze(projectRoot, milestone);
            } else {
                // plan 流程全部交給 Orchestrator
                Orchestrator orchestrator =
                        new Orchestrator(projectRoot);

                String report = orchestrator.executePlan(milestone);

                System.out.println(report);
            }

        } catch (IllegalArgumentException e) {
            System.err.println("參數錯誤：" + e.getMessage());

        } catch (IllegalStateException e) {
            System.err.println("環境設定錯誤：" + e.getMessage());
            System.err.println("請確認從 harness/ 目錄執行。");

        } catch (IOException e) {
            System.err.println("檔案讀取失敗：" + e.getMessage());

        } catch (Exception e) {
            System.err.println("執行時發生未預期錯誤：" + e.getMessage());
            e.printStackTrace(System.err);
        }
    }

    /**
     * analyze 模式：
     * 分析指定 Milestone 的任務完成狀態。
     */
    private static void runAnalyze(
            Path projectRoot,
            String milestone) throws Exception {

        System.out.println("[1/3] 載入 Steering...");

        Path steeringDir = projectRoot.resolve(".kiro/steering");
        ContextBuilder contextBuilder =
                new ContextBuilder(steeringDir);

        String steering = contextBuilder.buildSteeringOnly();

        System.out.println("[2/3] 擷取 Milestone 任務...");

        Path tasksFile = projectRoot.resolve("docs/tasks.md");
        MilestoneExtractor extractor =
                new MilestoneExtractor(tasksFile);

        String tasks = extractor.extract(milestone);

        System.out.println("[3/3] 掃描專案原始碼...");

        ProjectScanner scanner =
                new ProjectScanner(projectRoot);

        String sourceCode = scanner.scan();

        System.out.println("原始碼掃描完成，長度："
                + sourceCode.length());

        System.out.println();
        System.out.println("正在呼叫 Gemini 分析...");
        System.out.println();

        GeminiClient geminiClient = new GeminiClient();

        String tasksWithSteering =
                steering + "\n\n" + tasks;

        TaskAnalyzer analyzer =
                new TaskAnalyzer(geminiClient);

        String report =
                analyzer.analyze(tasksWithSteering, sourceCode);

        System.out.println("=".repeat(60));
        System.out.println("  分析報告 — Milestone " + milestone);
        System.out.println("=".repeat(60));
        System.out.println();
        System.out.println(report);
        System.out.println();
        System.out.println("分析完成");
    }

    private static void printUsage() {

        System.out.println();
        System.out.println("Havana Harness Runner");
        System.out.println();
        System.out.println("使用方式：");
        System.out.println("  mvn exec:java -Dexec.args=\"M1\"");
        System.out.println("  mvn exec:java -Dexec.args=\"analyze M1\"");
        System.out.println("  mvn exec:java -Dexec.args=\"plan M1\"");
        System.out.println();
        System.out.println("可用 Milestone：");

        for (String milestone : VALID_MILESTONES) {
            System.out.println("  " + milestone);
        }

        System.out.println();
    }
}
