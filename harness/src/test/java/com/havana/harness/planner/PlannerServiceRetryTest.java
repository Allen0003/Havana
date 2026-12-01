package com.havana.harness.planner;

import com.havana.harness.context.ContextBuilder;
import com.havana.harness.verifier.Verifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 驗證 PlannerService.plan() 的 Planner → Verifier 自動修正迴圈邏輯。
 *
 * <p>本測試不呼叫真實 Gemini API。
 * 透過 Reflection 把 PlannerService 內部的 geminiClient / planner / verifier
 * 替換為可控的假物件（Test Doubles），精確控制每次呼叫的回傳值，
 * 驗證重試迴圈的正確性。
 */
class PlannerServiceRetryTest {

    @TempDir
    Path tempDir;

    // 記錄每次 GeminiClient.ask() 收到的 prompt（驗證修正計畫是否帶入 FAIL 原因）
    private final List<String> capturedPrompts = new ArrayList<>();

    // ── 假物件工廠 ────────────────────────────────────────────────────────────

    /**
     * 建立一個可控的假 GeminiClient。
     * 每次呼叫 ask() 依序回傳 responses 裡的值；超出則回傳最後一個。
     * 同時把 prompt 記錄到 capturedPrompts。
     */
    private com.havana.harness.ai.GeminiClient fakeGemini(String... responses) {
        // GeminiClient 建構子會讀 gemini.properties，無法直接 new。
        // 透過 Reflection 建立未初始化的實例，再 override ask() 用 subclass 技巧。
        // 最簡方式：用 Constructor.newInstance bypass —— GeminiClient 只有一個建構子，
        // 且建構子裡的 IO 失敗會拋 IOException。
        // 解法：建一個繼承 GeminiClient 的假類別（內部匿名類）讓建構子不跑 IO。
        //
        // 由於 GeminiClient 沒有 protected/no-arg 建構子，
        // 我們改用 Objenesis 的思路：用 ReflectionFactory 跳過建構子。
        try {
            sun.reflect.ReflectionFactory rf =
                    sun.reflect.ReflectionFactory.getReflectionFactory();
            Constructor<?> objDef = Object.class.getDeclaredConstructor();
            Constructor<?> intConstr = rf.newConstructorForSerialization(
                    com.havana.harness.ai.GeminiClient.class, objDef);

            com.havana.harness.ai.GeminiClient base =
                    com.havana.harness.ai.GeminiClient.class.cast(intConstr.newInstance());

            // 包裝成可控的假物件（用 Proxy 或直接用子類覆寫 ask()）
            // 因為 GeminiClient.ask() 是 public non-final，可以用匿名子類覆寫
            Iterator<String> it = Arrays.asList(responses).iterator();
            List<String> responseList = Arrays.asList(responses);

            return new com.havana.harness.ai.GeminiClient() {
                private int callIdx = 0;

                @Override
                public String ask(String prompt) {
                    capturedPrompts.add(prompt);
                    int idx = Math.min(callIdx, responseList.size() - 1);
                    callIdx++;
                    return responseList.get(idx);
                }
                // 覆寫建構子裡的 IO 副作用：讓這個匿名類的 <init> 什麼都不做
                // ——但匿名類的建構子還是會呼叫 super()，所以還需要 bypass
                // 實際上這裡 new GeminiClient() {...} 的 super() 也會跑 IO，
                // 所以我們必須把 base（bypass 建構子的實例）的欄位注入到這個覆寫版本。
                // 最乾淨的方式：直接回傳 base 並用 Reflection 把 ask 的邏輯注入，
                // 或是走下面的更簡單路線：直接在 base 物件上注入 ask 的 lambda。
            };
        } catch (Exception e) {
            throw new RuntimeException("無法建立假 GeminiClient", e);
        }
    }

    // ↑ 上面的方式還是會呼叫 super() 觸發 IO。
    // 改用更直接的方式：讓 PlannerService 接受介面注入（但這需要改 PlannerService）。
    //
    // 最乾淨、不改 production code 的方式：
    // 直接建立 PlannerServiceStub，只替換 plan() 需要的協作者，
    // 透過 Reflection 注入 plannerService 的 private final 欄位。

    /**
     * 建立一個 PlannerService 的「骨架」：
     * - contextBuilder：讀 tempDir 的假檔案（不呼叫 Gemini）
     * - geminiClient / planner / verifier：由呼叫端用 Reflection 注入假物件
     *
     * 關鍵：用 Reflection bypass GeminiClient 的建構子 IO。
     */
    private PlannerService buildSkeleton() throws Exception {
        Path steeringDir = tempDir.resolve(".kiro/steering");
        Files.createDirectories(steeringDir);
        Files.writeString(steeringDir.resolve("project.md"), "# Steering");
        Path docsDir = tempDir.resolve("docs");
        Files.createDirectories(docsDir);
        Files.writeString(docsDir.resolve("tasks.md"), "## Tasks");

        ContextBuilder ctx = new ContextBuilder(steeringDir);

        // 用 ReflectionFactory 跳過 PlannerService 建構子（避免 new GeminiClient() 讀 IO）
        sun.reflect.ReflectionFactory rf =
                sun.reflect.ReflectionFactory.getReflectionFactory();
        Constructor<?> objCtor = Object.class.getDeclaredConstructor();
        Constructor<?> skeletonCtor = rf.newConstructorForSerialization(
                PlannerService.class, objCtor);
        PlannerService skeleton = (PlannerService) skeletonCtor.newInstance();

        // 注入 contextBuilder
        setField(skeleton, "contextBuilder", ctx);
        return skeleton;
    }

    /**
     * 建立一個回傳固定序列的假 GeminiClient（不呼叫真實 Gemini）。
     * 採用和 buildSkeleton 相同的 bypass 方式。
     */
    private com.havana.harness.ai.GeminiClient buildFakeGemini(String... responses)
            throws Exception {

        List<String> responseList = Arrays.asList(responses);

        sun.reflect.ReflectionFactory rf =
                sun.reflect.ReflectionFactory.getReflectionFactory();
        Constructor<?> objCtor = Object.class.getDeclaredConstructor();
        Constructor<?> ctor = rf.newConstructorForSerialization(
                com.havana.harness.ai.GeminiClient.class, objCtor);

        // 建立一個匿名子類（覆寫 ask()）的骨架
        // 因為 GeminiClient.ask() 是 public，可以 subclass 覆寫
        com.havana.harness.ai.GeminiClient fake = new com.havana.harness.ai.GeminiClient() {
            private int callIdx = 0;

            @Override
            public String ask(String prompt) {
                capturedPrompts.add(prompt);
                int idx = Math.min(callIdx, responseList.size() - 1);
                callIdx++;
                return responseList.get(idx);
            }
        };
        // ↑ GeminiClient() 的 super() 建構子會嘗試讀 gemini.properties，
        //   如果不存在會拋 IOException。
        // 所以我們不能直接 new。改用 bypass 實例，然後讓它的「ask」由 Reflection 或
        // 子物件實現。
        //
        // 最終方案：直接在 PlannerService 中用 bypass 建立 GeminiClient 骨架，
        // 再把「ask 邏輯」存在外部 List，透過靜態方法代理。

        return fake; // 實際上不會執行到這裡（上面會拋 IOException）
    }

    // ↑ 匿名子類方案最終還是會 hit super()。
    //
    // 最終乾淨方案：用 Thread-local 或靜態 mock holder，完全繞開 GeminiClient 的建構。
    // 在測試中引入一個 lightweight 的 TestGeminiClient 繼承 Object 並實作相同介面——
    // 但 GeminiClient 是 class 不是 interface，所以還是需要繞過建構子。
    //
    // ★ 解決方案：在測試 package 內建立一個 PlannerService 的子類，
    //   覆寫 plan() 中使用 geminiClient / planner / verifier 的部分。
    //   但這樣又需要改 visibility。
    //
    // ★★ 最終可行方案：直接建立一個 TestableGeminiClient（獨立類別），
    //    繞過建構子的 IO，只在 test scope 使用。見下方。

    // ── 測試專用 GeminiClient（test scope，繞過 IO 建構子） ─────────────────

    /**
     * 透過 ReflectionFactory bypass 建構子，建立一個可控的假 GeminiClient。
     * ask() 會依序回傳 responses 裡的值；超出則重複最後一個。
     */
    private com.havana.harness.ai.GeminiClient createControlledGemini(
            String... responses) throws Exception {

        List<String> responseList = new ArrayList<>(Arrays.asList(responses));

        // 1. bypass 建構子，建立空白 GeminiClient 骨架（不觸發 IO）
        sun.reflect.ReflectionFactory rf =
                sun.reflect.ReflectionFactory.getReflectionFactory();
        Constructor<?> objCtor = Object.class.getDeclaredConstructor();
        Constructor<?> bypassCtor = rf.newConstructorForSerialization(
                com.havana.harness.ai.GeminiClient.class, objCtor);
        com.havana.harness.ai.GeminiClient gemini =
                (com.havana.harness.ai.GeminiClient) bypassCtor.newInstance();

        // 2. GeminiClient.ask() 是 public，但是 instance method，
        //    我們無法在已建立的物件上「替換」方法。
        //    需要一個代理機制。
        //
        // 最終選擇：把 responses 存在 GeminiClient 物件的 private 欄位裡，
        // 並用自訂子類覆寫 ask()——但這需要在子類的 <init> 裡繞過 super()。
        //
        // ★★★ 真正的解決方案：
        //   建立 ControlledGeminiClient 繼承 GeminiClient，
        //   但用 ReflectionFactory bypass 其 super() 呼叫。
        //   然後注入 responses 欄位。

        // 建立 ControlledGeminiClient（靜態內部類，定義在下方）
        Constructor<?> controlledCtor = rf.newConstructorForSerialization(
                ControlledGeminiClient.class, objCtor);
        ControlledGeminiClient controlled =
                (ControlledGeminiClient) controlledCtor.newInstance();
        controlled.responses = responseList;
        controlled.capturedPromptsRef = capturedPrompts;
        return controlled;
    }

    /** 測試用 GeminiClient：依序回傳預設的 response 序列 */
    static class ControlledGeminiClient extends com.havana.harness.ai.GeminiClient {
        List<String> responses;
        List<String> capturedPromptsRef;
        private int callIdx = 0;

        // 此建構子不會被呼叫（由 ReflectionFactory bypass），所以不需要 super()
        ControlledGeminiClient() throws java.io.IOException {
            // bypass 後，這裡不會執行
            throw new UnsupportedOperationException("Use ReflectionFactory");
        }

        @Override
        public String ask(String prompt) {
            if (capturedPromptsRef != null) capturedPromptsRef.add(prompt);
            int idx = Math.min(callIdx, responses.size() - 1);
            callIdx++;
            return responses.get(idx);
        }
    }

    // ── 組裝 PlannerService 的輔助方法 ───────────────────────────────────────

    /**
     * 建立一個完整可測試的 PlannerService：
     * - contextBuilder 讀 tempDir 的假檔案
     * - geminiClient 使用 ControlledGeminiClient（不呼叫真實 Gemini）
     * - planner 使用真實 Planner（驗證 prompt 組合正確）
     * - verifier 使用真實 Verifier（內部注入假 GeminiClient）
     */
    private PlannerService buildService(String... geminiResponses) throws Exception {
        // 1. 建立 contextBuilder
        Path steeringDir = tempDir.resolve(".kiro/steering");
        Files.createDirectories(steeringDir);
        Files.writeString(steeringDir.resolve("project.md"), "# Steering");
        Path docsDir = tempDir.resolve("docs");
        Files.createDirectories(docsDir);
        Files.writeString(docsDir.resolve("tasks.md"), "## Tasks");
        ContextBuilder ctx = new ContextBuilder(steeringDir);

        // 2. 建立 PlannerService 骨架（bypass 建構子）
        sun.reflect.ReflectionFactory rf =
                sun.reflect.ReflectionFactory.getReflectionFactory();
        Constructor<?> objCtor = Object.class.getDeclaredConstructor();

        Constructor<?> serviceCtor = rf.newConstructorForSerialization(
                PlannerService.class, objCtor);
        PlannerService service = (PlannerService) serviceCtor.newInstance();

        // 3. 建立受控 GeminiClient
        com.havana.harness.ai.GeminiClient fakeGemini =
                createControlledGemini(geminiResponses);

        // 4. 注入所有欄位
        setField(service, "contextBuilder", ctx);
        setField(service, "planner",        new Planner());
        setField(service, "geminiClient",   fakeGemini);
        setField(service, "verifier",       new Verifier(fakeGemini));

        capturedPrompts.clear();
        return service;
    }

    private static void setField(Object target, String name, Object value)
            throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    // ── Verifier.isPassed() 單元測試 ─────────────────────────────────────────

    @Test
    void isPassed_returnsTrueWhenOnlyPassPresent() {
        assertThat(Verifier.isPassed("計畫看起來沒問題。\nPASS")).isTrue();
        assertThat(Verifier.isPassed("PASS")).isTrue();
        assertThat(Verifier.isPassed("沒有違規，pass")).isTrue(); // 大小寫不敏感
    }

    @Test
    void isPassed_returnsFalseWhenFailPresent() {
        assertThat(Verifier.isPassed("有問題。\nFAIL")).isFalse();
        assertThat(Verifier.isPassed("FAIL")).isFalse();
    }

    @Test
    void isPassed_failTakesPriorityOverPass() {
        // 兩者都出現時（不正常，但防禦性處理），FAIL 優先
        assertThat(Verifier.isPassed("PASS，但也有 FAIL")).isFalse();
    }

    @Test
    void isPassed_returnsFalseForNullOrBlank() {
        assertThat(Verifier.isPassed(null)).isFalse();
        assertThat(Verifier.isPassed("")).isFalse();
        assertThat(Verifier.isPassed("   ")).isFalse();
    }

    @Test
    void isPassed_returnsFalseWhenNeitherKeyword() {
        assertThat(Verifier.isPassed("計畫有些問題需要注意")).isFalse();
    }

    // ── Planner.createRevisionPlan() 單元測試 ────────────────────────────────

    @Test
    void createRevisionPlan_containsAllInputs() {
        Planner planner = new Planner();

        String prompt = planner.createRevisionPlan(
                "需求：增加計分功能",
                "規範：Controller 不寫邏輯",
                "計畫 v1：在 Controller 裡計分",
                "問題：Controller 包含業務邏輯，違反規範"
        );

        assertThat(prompt)
                .contains("需求：增加計分功能")
                .contains("規範：Controller 不寫邏輯")
                .contains("計畫 v1：在 Controller 裡計分")
                .contains("問題：Controller 包含業務邏輯，違反規範")
                .contains("修正");
    }

    // ── plan() 重試迴圈整合測試 ──────────────────────────────────────────────

    /**
     * 情境：第一次 Verifier 就 PASS。
     * 預期：只呼叫 Gemini 兩次（1 次產生計畫 + 1 次驗證），報告含 PASS。
     */
    @Test
    void plan_passOnFirstAttempt_noRetry() throws Exception {
        PlannerService service = buildService(
                "這是第一版計畫",      // ask() 第 1 次：Planner 產生計畫
                "計畫符合規範。\nPASS"  // ask() 第 2 次：Verifier 驗證
        );

        String result = service.plan("增加計分功能");

        assertThat(result)
                .contains("這是第一版計畫")
                .contains("PASS")
                .doesNotContain("已停止")
                .contains("第 1 次即通過");

        // Gemini 被呼叫 2 次（計畫 + 驗證）
        assertThat(capturedPrompts).hasSize(2);
    }

    /**
     * 情境：第一次 FAIL，第二次修正後 PASS。
     * 預期：Gemini 被呼叫 4 次（計畫 + 驗證 FAIL + 修正計畫 + 再驗證 PASS）。
     */
    @Test
    void plan_passOnSecondAttempt_oneRetry() throws Exception {
        PlannerService service = buildService(
                "v1：在 Controller 裡計分",           // 計畫 v1
                "Controller 有業務邏輯，違規。\nFAIL", // 驗證 v1 → FAIL
                "v2：計分邏輯移到 GameEngineService",   // 修正後計畫 v2
                "計畫符合規範。\nPASS"                  // 驗證 v2 → PASS
        );

        String result = service.plan("增加計分功能");

        assertThat(result)
                .contains("v2：計分邏輯移到 GameEngineService")
                .contains("PASS")
                .contains("第 2 次修正後通過")
                .doesNotContain("已停止");

        assertThat(capturedPrompts).hasSize(4);

        // 第 3 個 prompt（索引 2）是 createRevisionPlan，應包含舊計畫與 FAIL 原因
        assertThat(capturedPrompts.get(2))
                .contains("v1：在 Controller 裡計分")
                .contains("Controller 有業務邏輯，違規。\nFAIL");
    }

    /**
     * 情境：三次都 FAIL，耗盡重試次數。
     * 預期：回傳失敗報告，不呼叫 KiroExecutor。
     */
    @Test
    void plan_failAllAttempts_stopsAfterMaxRetries() throws Exception {
        PlannerService service = buildService(
                "計畫 v1",    // 計畫 v1
                "FAIL 原因1", // 驗證 v1 → FAIL
                "計畫 v2",    // 修正計畫 v2
                "FAIL 原因2", // 驗證 v2 → FAIL
                "計畫 v3",    // 修正計畫 v3
                "FAIL 原因3"  // 驗證 v3 → FAIL（第 3 次，停止）
        );

        String result = service.plan("增加計分功能");

        assertThat(result)
                .contains("已停止")
                .contains("不執行 Kiro")
                .contains("已重試 3 次")
                .doesNotContain("第 1 次即通過")
                .doesNotContain("修正後通過");

        // 3 次計畫 + 3 次驗證 = 6 次
        assertThat(capturedPrompts).hasSize(6);
    }

    /**
     * 情境：第一次 FAIL，第二次 FAIL，第三次 PASS（邊界情況）。
     */
    @Test
    void plan_passOnThirdAttempt_twoRetries() throws Exception {
        PlannerService service = buildService(
                "計畫 v1",             // 計畫 v1
                "FAIL 原因1",          // 驗證 v1 → FAIL
                "計畫 v2",             // 修正計畫 v2
                "FAIL 原因2",          // 驗證 v2 → FAIL
                "計畫 v3（最終）",      // 修正計畫 v3
                "計畫符合規範。\nPASS"  // 驗證 v3 → PASS
        );

        String result = service.plan("增加計分功能");

        assertThat(result)
                .contains("PASS")
                .contains("第 3 次修正後通過")
                .doesNotContain("已停止");

        assertThat(capturedPrompts).hasSize(6);
    }

    @Test
    void maxRetriesConstant_isThree() {
        assertThat(PlannerService.MAX_RETRIES).isEqualTo(3);
    }
}
