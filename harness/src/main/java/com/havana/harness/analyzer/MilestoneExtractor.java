package com.havana.harness.analyzer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 從 docs/tasks.md 中擷取指定 Milestone 的任務區塊。
 *
 * <p>tasks.md 的結構是以 {@code ## Milestone N — 標題} 作為區塊分隔符號，
 * 例如：
 * <pre>
 * ## Milestone 1 — 領域模型與核心遊戲引擎
 * ## Milestone 3.5 — 單人遊戲與 AI 對手擴充
 * </pre>
 *
 * <p>輸入的 milestone 參數格式對應規則：
 * <ul>
 *   <li>"M0"   → 匹配 "Milestone 0"</li>
 *   <li>"M1"   → 匹配 "Milestone 1"</li>
 *   <li>"M3.5" → 匹配 "Milestone 3.5"</li>
 *   <li>"M4"   → 匹配 "Milestone 4"</li>
 * </ul>
 */
public class MilestoneExtractor {

    // tasks.md 中 Milestone 區塊的 Markdown 標題前綴
    private static final String MILESTONE_HEADING_PREFIX = "## Milestone ";

    private final Path tasksFile;

    public MilestoneExtractor(Path tasksFile) {
        this.tasksFile = tasksFile;
    }

    /**
     * 從 tasks.md 擷取指定 Milestone 的文字區塊。
     *
     * @param milestone 形如 "M0"、"M1"、"M3.5" 的 Milestone 識別碼（大小寫不敏感）
     * @return 該 Milestone 的 Markdown 內容（從標題行到下一個 ## 之前）
     * @throws IOException           讀取 tasks.md 失敗
     * @throws IllegalArgumentException tasks.md 中找不到對應的 Milestone
     */
    public String extract(String milestone) throws IOException {

        if (!Files.isRegularFile(tasksFile)) {
            throw new IllegalStateException(
                    "Tasks file not found: " + tasksFile
            );
        }

        // 將 "M1" → "1"、"M3.5" → "3.5"，不分大小寫
        String milestoneNumber = parseMilestoneNumber(milestone);

        // 要搜尋的標題片段，例如 "## Milestone 3.5"
        String targetHeading = MILESTONE_HEADING_PREFIX + milestoneNumber;

        List<String> allLines = Files.readAllLines(tasksFile);

        // 找到目標 Milestone 的起始行索引
        int startIndex = findStartIndex(allLines, targetHeading);

        if (startIndex < 0) {
            throw new IllegalArgumentException(
                    "找不到 Milestone '" + milestone + "'（對應 '" + targetHeading
                            + "'）於 " + tasksFile
            );
        }

        // 擷取從 startIndex 到下一個 ## 標題之前的所有行
        return extractBlock(allLines, startIndex);
    }

    /**
     * 將使用者輸入的 Milestone 識別碼轉換為數字字串。
     * <ul>
     *   <li>"M1"   → "1"</li>
     *   <li>"m3.5" → "3.5"</li>
     * </ul>
     *
     * @throws IllegalArgumentException 格式不符合 "M{number}" 規則
     */
    private String parseMilestoneNumber(String milestone) {
        if (milestone == null || milestone.isBlank()) {
            throw new IllegalArgumentException("Milestone 參數不可為空");
        }

        String trimmed = milestone.trim();

        // 允許大小寫，例如 "m1"、"M3.5"
        if (!trimmed.toUpperCase().startsWith("M")) {
            throw new IllegalArgumentException(
                    "Milestone 格式錯誤（應為 M0、M1、M3.5 等）：" + milestone
            );
        }

        String number = trimmed.substring(1); // 去掉開頭的 "M" 或 "m"
        if (number.isBlank()) {
            throw new IllegalArgumentException(
                    "Milestone 編號不可為空：" + milestone
            );
        }

        return number;
    }

    /**
     * 在所有行中找到目標標題所在的行索引。
     * 比對時忽略大小寫，且只比對「起始片段」（標題後面可能還有說明文字）。
     *
     * @return 找到的行索引；找不到則回傳 -1
     */
    private int findStartIndex(List<String> lines, String targetHeading) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().toLowerCase()
                    .startsWith(targetHeading.toLowerCase())) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 從 startIndex 開始，收集直到下一個 "## " 標題（不含）之前的所有行。
     * 如果到達檔案結尾，就收集到最後一行。
     */
    private String extractBlock(List<String> lines, int startIndex) {
        List<String> blockLines = new ArrayList<>();

        for (int i = startIndex; i < lines.size(); i++) {
            // 遇到下一個二級標題（不是自己）時停止
            if (i > startIndex && lines.get(i).startsWith("## ")) {
                break;
            }
            blockLines.add(lines.get(i));
        }

        return String.join("\n", blockLines).trim();
    }
}
