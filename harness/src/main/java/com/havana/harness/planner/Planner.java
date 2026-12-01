package com.havana.harness.planner;

import java.util.List;
import java.util.stream.Collectors;

public class Planner {

    // ── 原有方法（保留不動） ──────────────────────────────────────────────────

    public String createPlan(String requirement, String context) {

        return """
                開發需求：
                %s

                專案開發規範：
                %s

                請根據以上資訊，產生開發計畫。
                """.formatted(requirement, context);
    }

    /**
     * 組合「修正計畫」Prompt，在 Verifier 回傳 FAIL 後使用。
     *
     * <p>把上一次的計畫與 Verifier 指出的具體錯誤原因一起帶入，
     * 要求 Gemini 針對問題修正，而不是從頭重寫。
     *
     * @param requirement       原始需求
     * @param context           Steering 規範
     * @param previousPlan      上一次 Gemini 產生的計畫（需要被修正的版本）
     * @param verifierFeedback  Verifier 回傳的 FAIL 原因
     * @return 組合好的修正 prompt
     */
    public String createRevisionPlan(
            String requirement,
            String context,
            String previousPlan,
            String verifierFeedback) {

        return """
                開發需求：
                %s

                專案開發規範：
                %s

                【上一版開發計畫（有問題，需要修正）】
                %s

                【Verifier 指出的問題】
                %s

                請根據 Verifier 指出的具體問題，修正上一版開發計畫。
                只修正有問題的部分，不要改動沒有問題的部分。
                不要產生程式碼，只產生修正後的計畫文字。
                """.formatted(requirement, context, previousPlan, verifierFeedback);
    }

    // ── 新增方法：針對 INCOMPLETE 任務產生具體修改計畫 prompt ─────────────────

    /**
     * 組合「修改計畫」Prompt，送給 Gemini。
     *
     * <p>只傳入 {@code incompleteTasks}（INCOMPLETE 清單），
     * 不傳 COMPLETED 與 NEEDS_REVIEW，確保已完成的任務不會被重寫。
     *
     * <p>Prompt 要求 Gemini 針對每項未完成任務輸出：
     * <ol>
     *   <li>要修改哪些檔案（含完整路徑）</li>
     *   <li>每個檔案要修改什麼</li>
     *   <li>預期達成什麼結果</li>
     *   <li>要執行哪些測試</li>
     * </ol>
     *
     * @param steering       Steering 規範（僅規範，不含 tasks.md）
     * @param sourceCode     ProjectScanner 掃描的原始碼
     * @param incompleteTasks 只有 INCOMPLETE 任務的清單
     * @return 組合好的 prompt 字串
     */
    public String createChangesPlan(
            String steering,
            String sourceCode,
            List<AnalysisResult.TaskResult> incompleteTasks) {

        if (incompleteTasks.isEmpty()) {
            // 沒有未完成任務，不應呼叫此方法；但防禦性處理
            return "（所有任務皆已完成，無需產生修改計畫）";
        }

        // 把 INCOMPLETE 任務格式化成條列清單，每項包含 ID、名稱、缺少內容
        String taskList = incompleteTasks.stream()
                .map(t -> """
                        - 任務 ID：%s
                          任務名稱：%s
                          判斷理由：%s
                          尚缺少的內容：%s
                        """.formatted(
                        t.taskId(),
                        t.taskName(),
                        t.reason().isBlank() ? "(無)" : t.reason(),
                        t.missing().isBlank() ? "(無)" : t.missing()
                ))
                .collect(Collectors.joining("\n"));

        return """
                你是一位資深 Java Spring Boot 與 Angular 工程師。

                以下是 Havana 古巴骨牌專案中尚未完成的任務清單。
                請針對每一項未完成任務，產生一份具體的修改計畫。

                重要限制：
                1. 只能針對以下「未完成任務」產生修改計畫，不可修改或重寫已完成的功能。
                2. 不可自行推測不在清單中的任務已完成或未完成。
                3. 不可直接產生程式碼，只產生計畫。
                4. NEEDS_REVIEW 的任務已標記為需人工確認，不在本次計畫範圍。

                ===== 專案開發規範 (Steering) =====
                %s

                ===== 未完成任務清單（INCOMPLETE only）=====
                %s

                ===== 現有程式碼 =====
                %s

                請為每一項未完成任務輸出以下格式：

                ## 任務 [任務 ID]：[任務名稱]

                ### 要修改的檔案
                - `路徑/檔案名稱`：說明要修改什麼

                ### 修改內容說明
                具體描述要做什麼改動，不要貼程式碼

                ### 預期結果
                完成後會達成什麼效果

                ### 要執行的測試
                - 測試類別名稱：說明測試內容

                ---
                """.formatted(steering, taskList, sourceCode);
    }
}
