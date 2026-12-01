
package com.havana.harness.verifier;

import com.havana.harness.ai.GeminiClient;
import java.io.IOException;

public class Verifier {

    private final GeminiClient geminiClient;

    public Verifier(GeminiClient geminiClient) {
        this.geminiClient = geminiClient;
    }

    public String verify(String requirement, String context, String plan)
            throws IOException {

        String prompt = """
                你是一位嚴格的 Java 程式碼審查員。

                請根據以下專案規範，檢查開發計畫。

                【使用者需求】
                %s

                【專案規範】
                %s

                【AI 產生的開發計畫】
                %s

                請檢查：
                1. 是否違反專案規範？
                2. 是否有 Controller 包含商業邏輯？
                3. 是否缺少必要的單元測試？
                4. 是否提到不合理或未確認存在的類別、方法？

                最後請明確給出結果：
                PASS：沒有發現明顯違規。
                FAIL：有發現問題，並列出原因。

                不要修改任何程式碼。
                """.formatted(requirement, context, plan);

        return geminiClient.ask(prompt);
        //Gemini 回傳檢查結果。
    }

    /**
     * 判斷 Verifier 回傳的文字是否代表通過驗證。
     *
     * <p>Gemini 的回傳格式末尾通常是「PASS」或「FAIL」。
     * 只要全文包含獨立的 "PASS" 且不包含 "FAIL"，就視為通過。
     * 若兩者都存在（不預期，但防禦性處理），優先視為 FAIL。
     *
     * @param verificationOutput Verifier.verify() 的回傳字串
     * @return true 表示 PASS；false 表示 FAIL 或無法判斷
     */
    public static boolean isPassed(String verificationOutput) {
        if (verificationOutput == null || verificationOutput.isBlank()) {
            return false;
        }
        // 轉大寫後比對，避免大小寫問題
        String upper = verificationOutput.toUpperCase();
        boolean hasFail = upper.contains("FAIL");
        boolean hasPass = upper.contains("PASS");
        // FAIL 優先：有 FAIL 就不算過
        return hasPass && !hasFail;
    }
}
