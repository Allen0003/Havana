package com.havana.harness.planner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TaskAnalyzer 輸出的解析結果。
 *
 * <p>TaskAnalyzer 回傳的文字格式如下（每項任務重複一次）：
 * <pre>
 * 任務 ID：M1-1
 * 任務名稱：實作 Tile record
 * 狀態：COMPLETED
 * 程式碼證據：...
 * 判斷理由：...
 * 尚缺少的內容：...
 * </pre>
 *
 * <p>本類別掃描這段文字，把每項任務依狀態分入三個清單：
 * <ul>
 *   <li>{@link #completed} — 已完成，不得列入修改計畫</li>
 *   <li>{@link #incomplete} — 未完成，需要產生修改計畫</li>
 *   <li>{@link #needsReview} — 需要人工確認，不可直接當成未完成</li>
 * </ul>
 */
public class AnalysisResult {

    /** 單一任務的解析結果 */
    public record TaskResult(
            String taskId,
            String taskName,
            TaskStatus status,
            String evidence,
            String reason,
            String missing
    ) {
        @Override
        public String toString() {
            return "TaskResult{id='%s', name='%s', status=%s}"
                    .formatted(taskId, taskName, status);
        }
    }

    /** 任務狀態枚舉 */
    public enum TaskStatus {
        COMPLETED, INCOMPLETE, NEEDS_REVIEW;

        /**
         * 從 Gemini 回傳的狀態字串解析（大小寫不敏感）。
         * 無法識別的字串一律視為 NEEDS_REVIEW，不會拋出例外。
         */
        static TaskStatus parse(String raw) {
            if (raw == null) return NEEDS_REVIEW;
            String upper = raw.trim().toUpperCase();
            return switch (upper) {
                case "COMPLETED"    -> COMPLETED;
                case "INCOMPLETE"   -> INCOMPLETE;
                case "NEEDS_REVIEW" -> NEEDS_REVIEW;
                default             -> NEEDS_REVIEW; // 保守：不認識的都需要人工確認
            };
        }
    }

    // ── 解析用 Pattern ────────────────────────────────────────────────────────

    // 匹配「任務 ID：M1-1」或「**任務 ID：M1-1**」（Gemini 有時會加 markdown bold）
    private static final Pattern ID_PATTERN =
            Pattern.compile("任務\\s*ID[：:]\\s*\\*{0,2}([\\w.\\-]+)\\*{0,2}",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern NAME_PATTERN =
            Pattern.compile("任務\\s*名稱[：:]\\s*\\*{0,2}(.+?)\\*{0,2}$",
                    Pattern.MULTILINE | Pattern.CASE_INSENSITIVE);

    private static final Pattern STATUS_PATTERN =
            Pattern.compile("狀態[：:]\\s*\\*{0,2}(COMPLETED|INCOMPLETE|NEEDS_REVIEW)\\*{0,2}",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern EVIDENCE_PATTERN =
            Pattern.compile("程式碼證據[：:]\\s*(.*?)(?=判斷理由[：:]|尚缺少|$)",
                    Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Pattern REASON_PATTERN =
            Pattern.compile("判斷理由[：:]\\s*(.*?)(?=尚缺少|任務\\s*ID|$)",
                    Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Pattern MISSING_PATTERN =
            Pattern.compile("尚缺少的內容[：:]\\s*(.*?)(?=任務\\s*ID|$)",
                    Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    // ── 資料欄位 ──────────────────────────────────────────────────────────────

    private final List<TaskResult> completed    = new ArrayList<>();
    private final List<TaskResult> incomplete   = new ArrayList<>();
    private final List<TaskResult> needsReview  = new ArrayList<>();

    /** 原始 Gemini 輸出（供除錯用） */
    private final String rawOutput;

    // ── 建構 ──────────────────────────────────────────────────────────────────

    private AnalysisResult(String rawOutput) {
        this.rawOutput = rawOutput;
    }

    /**
     * 解析 TaskAnalyzer 的 Gemini 輸出文字，回傳結構化的 AnalysisResult。
     *
     * @param geminiOutput TaskAnalyzer.analyze() 的回傳值
     * @return 解析後的 AnalysisResult
     */
    public static AnalysisResult parse(String geminiOutput) {
        AnalysisResult result = new AnalysisResult(geminiOutput);

        // 以「任務 ID：」作為分隔符號，把整段輸出切成每個任務的區塊
        String[] blocks = geminiOutput.split("(?=任務\\s*ID[：:])");

        for (String block : blocks) {
            if (block.isBlank()) continue;

            String id      = extractFirst(ID_PATTERN,       block, "(unknown)");
            String name    = extractFirst(NAME_PATTERN,     block, "(unnamed)").trim();
            String status  = extractFirst(STATUS_PATTERN,   block, "NEEDS_REVIEW");
            String evidence= extractFirst(EVIDENCE_PATTERN, block, "").trim();
            String reason  = extractFirst(REASON_PATTERN,   block, "").trim();
            String missing = extractFirst(MISSING_PATTERN,  block, "").trim();

            TaskResult task = new TaskResult(
                    id, name, TaskStatus.parse(status), evidence, reason, missing
            );

            switch (task.status()) {
                case COMPLETED    -> result.completed.add(task);
                case INCOMPLETE   -> result.incomplete.add(task);
                case NEEDS_REVIEW -> result.needsReview.add(task);
            }
        }

        return result;
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    /** 已完成的任務清單（不得列入修改計畫） */
    public List<TaskResult> getCompleted()   { return Collections.unmodifiableList(completed); }

    /** 未完成的任務清單（需要產生修改計畫） */
    public List<TaskResult> getIncomplete()  { return Collections.unmodifiableList(incomplete); }

    /** 需要人工確認的任務清單（不可直接視為未完成） */
    public List<TaskResult> getNeedsReview() { return Collections.unmodifiableList(needsReview); }

    /** 原始 Gemini 輸出 */
    public String getRawOutput()             { return rawOutput; }

    /** 是否所有任務都已完成（沒有 INCOMPLETE） */
    public boolean isAllCompleted() {
        return incomplete.isEmpty();
    }

    /**
     * 產生摘要文字，供 HarnessRunner 印出進度。
     * 格式：「COMPLETED: N，INCOMPLETE: N，NEEDS_REVIEW: N」
     */
    public String summary() {
        return "COMPLETED: %d，INCOMPLETE: %d，NEEDS_REVIEW: %d"
                .formatted(completed.size(), incomplete.size(), needsReview.size());
    }

    // ── 私有輔助 ──────────────────────────────────────────────────────────────

    private static String extractFirst(Pattern pattern, String text, String fallback) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1).trim() : fallback;
    }
}
