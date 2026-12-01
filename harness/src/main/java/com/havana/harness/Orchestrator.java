package com.havana.harness;

import com.havana.harness.analyzer.MilestoneExtractor;
import com.havana.harness.analyzer.ProjectScanner;
import com.havana.harness.context.ContextBuilder;
import com.havana.harness.executor.KiroExecutor;
import com.havana.harness.planner.PlannerService;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Harness 流程總指揮。
 *
 * 1. 讀取 Steering
 * 2. 擷取指定 Milestone 任務
 * 3. 掃描 Havana 原始碼
 * 4. 呼叫 PlannerService 產生修改計畫並驗證
 * 5. 驗證通過後呼叫 Kiro 修改程式碼
 */
public class Orchestrator {

    private final Path projectRoot;

    public Orchestrator(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    /**
     * 執行指定 Milestone 的 Harness 流程。
     */
    public String executePlan(String milestone) throws IOException {

        System.out.println("[Orchestrator] 開始執行 " + milestone);

        // Step 1：讀取 Steering
        System.out.println("[1/4] 載入 Steering...");

        Path steeringDir = projectRoot.resolve(".kiro/steering");
        ContextBuilder contextBuilder = new ContextBuilder(steeringDir);
        String steering = contextBuilder.buildSteeringOnly();

        // Step 2：擷取 Milestone 任務
        System.out.println("[2/4] 擷取 Milestone 任務...");

        Path tasksFile = projectRoot.resolve("docs/tasks.md");
        MilestoneExtractor extractor = new MilestoneExtractor(tasksFile);
        String tasks = extractor.extract(milestone);

        // Step 3：掃描原始碼
        System.out.println("[3/4] 掃描專案原始碼...");

        ProjectScanner scanner = new ProjectScanner(projectRoot);
        String sourceCode = scanner.scan();

        System.out.println("原始碼掃描完成，長度：" + sourceCode.length());

        // Step 4：產生修改計畫並驗證
        System.out.println("[4/4] 呼叫 PlannerService...");

        PlannerService plannerService = new PlannerService(contextBuilder);

        String report = plannerService.planChanges(
                steering,
                tasks,
                sourceCode
        );

        System.out.println("\n" + report);

        // Verifier 未通過，不執行 Kiro
        if (!report.contains("PASS") || report.contains("FAIL")) {
            System.out.println(
                    "[Orchestrator] Verifier 未通過，停止執行 Kiro"
            );
            return report;
        }

        // Step 5：Verifier 通過，呼叫 Kiro
        System.out.println(
                "\n[Orchestrator] Verifier 通過，開始呼叫 Kiro..."
        );

        KiroExecutor kiroExecutor = new KiroExecutor();

        String kiroResult;

        try {
            kiroResult = kiroExecutor.execute(
                    "請根據以下開發計畫，直接修改目前 Havana 專案的程式碼。" +
                            "遵守 .kiro/steering/project.md。" +
                            "修改前先檢查現有程式，不要重複建立功能。" +
                            "完成後請執行相關單元測試。\n\n" +
                            report
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("等待 Kiro 執行時被中斷", e);
        }

        System.out.println("[Orchestrator] Kiro 執行完成");

        report += "\n\n## Kiro 執行結果\n\n" + kiroResult;

        return report;
    }
}
