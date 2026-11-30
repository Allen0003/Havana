
package com.havana.harness.planner;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnalysisResultTest {

    @Test
    void shouldSeparateTasksByStatus() {

        String geminiOutput = """
                任務 ID：M1-1
                任務名稱：實作 Tile record
                狀態：COMPLETED
                程式碼證據：Tile.java
                判斷理由：已完成
                尚缺少的內容：無

                任務 ID：M1-2
                任務名稱：實作牌組初始化
                狀態：INCOMPLETE
                程式碼證據：無
                判斷理由：尚未實作
                尚缺少的內容：牌組初始化邏輯

                任務 ID：M1-3
                任務名稱：實作測試
                狀態：NEEDS_REVIEW
                程式碼證據：證據不足
                判斷理由：無法確認
                尚缺少的內容：無
                """;

        AnalysisResult result = AnalysisResult.parse(geminiOutput);

        assertEquals(1, result.getCompleted().size());
        assertEquals(1, result.getIncomplete().size());
        assertEquals(1, result.getNeedsReview().size());

        assertEquals("M1-1", result.getCompleted().get(0).taskId());
        assertEquals("M1-2", result.getIncomplete().get(0).taskId());
        assertEquals("M1-3", result.getNeedsReview().get(0).taskId());
    }

    @Test
    void completedAndNeedsReviewTasksShouldNotEnterChangesPlan() {

        AnalysisResult result = AnalysisResult.parse("""
                任務 ID：M1-1
                任務名稱：已完成的 Tile record
                狀態：COMPLETED
                程式碼證據：Tile.java
                判斷理由：已完成
                尚缺少的內容：無

                任務 ID：M1-2
                任務名稱：未完成的牌組初始化
                狀態：INCOMPLETE
                程式碼證據：無
                判斷理由：尚未實作
                尚缺少的內容：初始化邏輯

                任務 ID：M1-3
                任務名稱：需要人工確認的測試
                狀態：NEEDS_REVIEW
                程式碼證據：證據不足
                判斷理由：需要確認
                尚缺少的內容：無
                """);

        Planner planner = new Planner();

        String prompt = planner.createChangesPlan(
                "Steering 規範",
                "現有程式碼",
                result.getIncomplete()
        );

        assertTrue(prompt.contains("M1-2"));

        assertFalse(prompt.contains("M1-1"));
        assertFalse(prompt.contains("M1-3"));

        assertFalse(prompt.contains("已完成的 Tile record"));
        assertFalse(prompt.contains("需要人工確認的測試"));
    }
}
