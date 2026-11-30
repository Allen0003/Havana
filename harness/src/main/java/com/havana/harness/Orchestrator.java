
package com.havana.harness;

import com.havana.harness.analyzer.MilestoneExtractor;
import com.havana.harness.analyzer.ProjectScanner;
import com.havana.harness.context.ContextBuilder;
import com.havana.harness.planner.PlannerService;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Harness 流程總指揮。
 *
 * 負責協調 plan 模式的完整執行流程：
 *
 * 1. 讀取 Steering
 * 2. 擷取指定 Milestone 任務
 * 3. 掃描 Havana 原始碼
 * 4. 呼叫 PlannerService 分析任務
 * 5. 產生修改計畫
 *
 * 不直接負責 AI 分析，也不修改專案程式碼。
 *
 *  # 計畫模式（分析 + 產生修改計畫）
 *    mvn exec:java -Dexec.args="plan M1"
 *    mvn exec:java -Dexec.args="plan M3.5"
 *
 */
public class Orchestrator {

    private final Path projectRoot;

    public Orchestrator(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    /**
     * 執行指定 Milestone 的 plan 流程。
     *
     * @param milestone 指定的 Milestone，例如 M1、M5
     * @return AI 分析與修改計畫報告
     */
    public String executePlan(String milestone) throws IOException {

        System.out.println("[Orchestrator] 開始執行 " + milestone);
        System.out.println();

        // Step 1：讀取 Steering
        System.out.println("[1/4] 載入 Steering...");

        Path steeringDir =
                projectRoot.resolve(".kiro/steering");

        ContextBuilder contextBuilder =
                new ContextBuilder(steeringDir);

        String steering =
                contextBuilder.buildSteeringOnly();

        // Step 2：擷取指定 Milestone
        System.out.println("[2/4] 擷取 Milestone 任務...");

        Path tasksFile =
                projectRoot.resolve("docs/tasks.md");

        MilestoneExtractor extractor =
                new MilestoneExtractor(tasksFile);

        String tasks =
                extractor.extract(milestone);

        // Step 3：掃描專案原始碼
        System.out.println("[3/4] 掃描專案原始碼...");

        ProjectScanner scanner =
                new ProjectScanner(projectRoot);

        String sourceCode =
                scanner.scan();

        System.out.println("原始碼掃描完成，長度："
                + sourceCode.length());

        // Step 4：呼叫 PlannerService
        System.out.println("[4/4] 呼叫 PlannerService...");
        System.out.println();

        PlannerService plannerService =
                new PlannerService(contextBuilder);

        String report =
                plannerService.planChanges(
                        steering,
                        tasks,
                        sourceCode
                );

        System.out.println();
        System.out.println("[Orchestrator] Plan 流程完成");

        return report;
    }
}
