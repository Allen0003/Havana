package com.havana.harness.planner;

import com.havana.harness.ai.GeminiClient;
import com.havana.harness.analyzer.TaskAnalyzer;
import com.havana.harness.context.ContextBuilder;
import com.havana.harness.verifier.Verifier;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

@Service
public class PlannerService {

    /**
     * Planner → Verifier 重試上限（含第一次，共最多呼叫 Gemini 2×MAX_RETRIES 次）
     */
    static final int MAX_RETRIES = 3;

    private final ContextBuilder contextBuilder;
    private final Planner planner;
    private final GeminiClient geminiClient;
    private final Verifier verifier;

    public PlannerService(ContextBuilder contextBuilder)
            throws IOException {

        this.contextBuilder = contextBuilder;
        this.planner = new Planner();
        this.geminiClient = new GeminiClient();
        this.verifier = new Verifier(geminiClient);
    }

    // ── 原有方法（加入重試迴圈） ──────────────────────────────────────────────

    /**
     * 產生開發計畫，並透過 Verifier 自動修正迴圈確保計畫品質。
     *
     * <p>流程：
     * <ol>
     *   <li>Planner 以 {@link Planner#createPlan} 產生初版計畫</li>
     *   <li>Verifier 檢查計畫</li>
     *   <li>若 PASS → 回傳計畫，結束</li>
     *   <li>若 FAIL → 把錯誤原因交給 {@link Planner#createRevisionPlan}，
     *       要求 Gemini 針對問題修正，然後再次驗證</li>
     *   <li>最多重試 {@value #MAX_RETRIES} 次；仍然 FAIL 則回傳最終結果與失敗說明，
     *       不呼叫 KiroExecutor</li>
     * </ol>
     *
     * @param requirement 使用者需求描述
     * @return 包含計畫與 Verifier 驗證結果的報告字串
     */
    public String plan(String requirement) throws IOException {

        String context = contextBuilder.buildContext();

        // 第一次：產生初版計畫
        String currentPlan = geminiClient.ask(
                planner.createPlan(requirement, context)
        );

        String verificationResult = null;

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {

            // Verifier 檢查目前計畫
            verificationResult = verifier.verify(requirement, context, currentPlan);

            if (Verifier.isPassed(verificationResult)) {
                // PASS：計畫通過，組裝報告後回傳
                return buildPassReport(currentPlan, verificationResult, attempt);
            }

            // FAIL：若還有重試機會，把問題交回 Planner 修正
            if (attempt < MAX_RETRIES) {
                currentPlan = geminiClient.ask(
                        planner.createRevisionPlan(
                                requirement, context, currentPlan, verificationResult)
                );
            }
        }

        // 耗盡重試次數仍 FAIL：回傳最終失敗報告，不呼叫 KiroExecutor
        return buildFailReport(currentPlan, verificationResult);
    }

    // ── 私有報告輔助方法 ──────────────────────────────────────────────────────

    /**
     * 計畫通過驗證時的報告格式
     */
    private static String buildPassReport(
            String plan, String verificationResult, int attemptsPassed) {

        String retryNote = attemptsPassed == 1
                ? "（第 1 次即通過）"
                : "（第 %d 次修正後通過）".formatted(attemptsPassed);

        return "【開發計畫】%s\n".formatted(retryNote)
                + plan
                + "\n\n【Verifier 檢查結果】PASS\n"
                + verificationResult;
    }

    /**
     * 耗盡重試次數仍未通過時的報告格式，不呼叫 KiroExecutor
     */
    private static String buildFailReport(String finalPlan, String finalVerification) {
        return "【開發計畫】（Verifier 驗證未通過，已停止，不執行 Kiro）\n"
                + finalPlan
                + "\n\n【Verifier 最終檢查結果】FAIL（已重試 "
                + MAX_RETRIES + " 次，仍未通過）\n"
                + finalVerification;
    }

    // ── planChanges() ─────────────────────────────────────────────────────────

    // ── planChanges() ─────────────────────────────────────────────────────────

    /**
     * 完整執行「分析 → 過濾 → 修改計畫」三階段流程。
     *
     * <p>流程說明：
     * <ol>
     *   <li>以 {@link TaskAnalyzer} 分析 Steering + Milestone 任務與程式碼</li>
     *   <li>以 {@link AnalysisResult#parse(String)} 解析結果，分類三種狀態</li>
     *   <li>若所有任務皆已完成，直接回傳無需修改的訊息，不呼叫第二次 Gemini</li>
     *   <li>以 {@link Planner#createChangesPlan} 組合 prompt，
     *       只傳 INCOMPLETE 任務，不傳 COMPLETED 與 NEEDS_REVIEW</li>
     *   <li>呼叫 Gemini 產生 Markdown 格式修改計畫</li>
     * </ol>
     *
     * <p>NEEDS_REVIEW 的任務會在報告中單獨列出，標記為需要人工確認，
     * 不會出現在修改計畫中，也不會被視為未完成。
     *
     * @param steering       Steering 規範（由 ContextBuilder.buildSteeringOnly() 取得）
     * @param milestoneTasks 指定 Milestone 的任務文字（由 MilestoneExtractor 取得）
     * @param sourceCode     ProjectScanner 掃描的原始碼
     * @return Markdown 格式的完整修改計畫報告
     */
    public String planChanges(
            String steering,
            String milestoneTasks,
            String sourceCode) throws IOException {

        // ── 第一階段：呼叫 TaskAnalyzer 分析完成度 ──────────────────────────
        TaskAnalyzer analyzer = new TaskAnalyzer(geminiClient);
        String tasksWithSteering = steering + "\n\n" + milestoneTasks;
        String analysisOutput = analyzer.analyze(tasksWithSteering, sourceCode);

        // ── 第二階段：解析分析結果，分類任務狀態 ────────────────────────────
        AnalysisResult result = AnalysisResult.parse(analysisOutput);

        List<AnalysisResult.TaskResult> incomplete = result.getIncomplete();
        List<AnalysisResult.TaskResult> needsReview = result.getNeedsReview();
        List<AnalysisResult.TaskResult> completed = result.getCompleted();

        // ── 第三階段：依結果決定後續動作 ────────────────────────────────────
        StringBuilder report = new StringBuilder();

        // 附上分析摘要
        report.append("# Havana Harness — 修改計畫報告\n\n");
        report.append("## 分析摘要\n\n");
        report.append("> ").append(result.summary()).append("\n\n");

        // 已完成任務一覽（確認不會進入修改計畫）
        if (!completed.isEmpty()) {
            report.append("## 已完成任務（不列入修改計畫）\n\n");
            for (AnalysisResult.TaskResult t : completed) {
                report.append("- **").append(t.taskId()).append("** ")
                        .append(t.taskName()).append("\n");
            }
            report.append("\n");
        }

        // NEEDS_REVIEW 任務一覽（標記人工確認，不視為未完成）
        if (!needsReview.isEmpty()) {
            report.append("## 需要人工確認（NEEDS_REVIEW）\n\n");
            report.append("> 以下任務證據不足，請人工確認後再決定是否納入修改計畫。\n\n");
            for (AnalysisResult.TaskResult t : needsReview) {
                report.append("- **").append(t.taskId()).append("** ")
                        .append(t.taskName()).append("\n");
                if (!t.reason().isBlank()) {
                    report.append("  - 判斷理由：").append(t.reason()).append("\n");
                }
            }
            report.append("\n");
        }

        // 若沒有未完成任務，直接回傳（不呼叫第二次 Gemini）
        if (incomplete.isEmpty()) {
            if (!needsReview.isEmpty()) {
                report.append("## 目前沒有可直接產生修改計畫的任務\n\n");
                report.append("仍有任務需要人工確認，請確認後再決定是否修改。\n");
            } else {
                report.append("## 所有任務皆已完成\n\n");
                report.append("目前 Milestone 中沒有需要修改的任務，無需產生修改計畫。\n");
            }
            return report.toString();
        }

        // INCOMPLETE 任務一覽
        report.append("## 未完成任務（INCOMPLETE）\n\n");
        for (AnalysisResult.TaskResult t : incomplete) {
            report.append("- **").append(t.taskId()).append("** ")
                    .append(t.taskName()).append("\n");
            if (!t.missing().isBlank()) {
                report.append("  - 尚缺少：").append(t.missing()).append("\n");
            }
        }
        report.append("\n");

// ── 第四階段：Planner → Verifier 自動修正循環 ──

        String currentPlan = geminiClient.ask(
                planner.createChangesPlan(steering, sourceCode, incomplete)
        );

        String verification = "";

        for (int retry = 0; retry <= MAX_RETRIES; retry++) {

            System.out.println("\n[PlannerService] Verifier 檢查，第 "
                    + (retry + 1) + " 次");

            // Verifier 檢查目前計畫
            verification = verifier.verify(
                    milestoneTasks,
                    steering + "\n\n【目前專案原始碼】\n" + sourceCode,
                    currentPlan
            );

            // PASS：結束循環
            if (Verifier.isPassed(verification)) {

                System.out.println("[PlannerService] Verifier PASS");

                report.append("\n## 最終開發計畫\n\n");
                report.append(currentPlan);

                report.append("\n\n## Verifier 驗證結果\n\n");
                report.append(verification);

                report.append("\n\n【HARNESS_VERIFIER_STATUS: PASS】");

                return report.toString();
            }

            // FAIL：還有重試機會，就交回 Planner 修正
            System.out.println("[PlannerService] Verifier FAIL");

            if (retry < MAX_RETRIES) {

                System.out.println("[PlannerService] 將錯誤交回 Planner 修正...");

                String revisionPrompt = planner.createRevisionPlan(
                        milestoneTasks,
                        steering + "\n\n【目前專案原始碼】\n" + sourceCode,
                        currentPlan,
                        verification
                );

                currentPlan = geminiClient.ask(revisionPrompt);
            }
        }

// 重試耗盡，停止執行
        report.append("\n## 最終開發計畫\n\n");
        report.append(currentPlan);

        report.append("\n\n## Verifier 最終驗證結果\n\n");
        report.append(verification);

        report.append("\n\n【HARNESS_VERIFIER_STATUS: FAIL】");

        System.out.println("[PlannerService] 已達重試上限，停止執行");

        return report.toString();
    }
}
