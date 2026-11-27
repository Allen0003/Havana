package com.havana.harness.analyzer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectScannerTest {

    @TempDir
    Path tempDir;

    // ── 輔助方法：在 tempDir 內建立符合 Havana 結構的最小根目錄 ──────────────

    /**
     * 建立符合 Havana 專案識別條件的最小目錄結構：
     * backend/、frontend/、docs/ 子目錄 + spec.md 檔案。
     */
    private void createHavanaProjectStructure() throws Exception {
        Files.createDirectories(tempDir.resolve("backend"));
        Files.createDirectories(tempDir.resolve("frontend"));
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("spec.md"), "# Havana Spec");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 原有測試
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldScanBackendFrontendAndProjectDocuments()
            throws Exception {

        // Arrange
        Path backendDir = tempDir.resolve("backend/src/main/java");
        Path frontendDir = tempDir.resolve("frontend/src");
        Path docsDir = tempDir.resolve("docs");
        Path nodeModulesDir = tempDir.resolve("frontend/node_modules");

        Files.createDirectories(backendDir);
        Files.createDirectories(frontendDir);
        Files.createDirectories(docsDir);
        Files.createDirectories(nodeModulesDir);

        // spec.md 是 Havana 根目錄的識別條件之一
        Files.writeString(tempDir.resolve("spec.md"), "# Havana Spec");

        Files.writeString(
                backendDir.resolve("Tile.java"),
                "public record Tile(int left, int right) {}"
        );

        Files.writeString(
                frontendDir.resolve("game.component.ts"),
                "export class GameComponent {}"
        );

        Files.writeString(
                docsDir.resolve("tasks.md"),
                "# Milestone 1"
        );

        Files.writeString(
                nodeModulesDir.resolve("ignored.ts"),
                "This should not be scanned"
        );

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result)
                .contains("backend/src/main/java/Tile.java")
                .contains("frontend/src/game.component.ts")
                .contains("docs/tasks.md")
                .contains("public record Tile")
                .contains("export class GameComponent")
                .doesNotContain("This should not be scanned");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 新增測試：排除目錄
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldExcludeGitDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path gitDir = tempDir.resolve(".git");
        Files.createDirectories(gitDir);
        Files.writeString(gitDir.resolve("config"), "[core]\n\trepositoryformatversion = 0");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain(".git");
    }

    @Test
    void shouldExcludeIdeaDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path ideaDir = tempDir.resolve(".idea");
        Files.createDirectories(ideaDir);
        Files.writeString(ideaDir.resolve("workspace.xml"), "<project version=\"4\" />");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain(".idea/workspace.xml");
    }

    @Test
    void shouldExcludeNodeModulesDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path nodeModules = tempDir.resolve("frontend/node_modules/some-lib");
        Files.createDirectories(nodeModules);
        Files.writeString(nodeModules.resolve("index.ts"), "// library code");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain("node_modules");
        assertThat(result).doesNotContain("library code");
    }

    @Test
    void shouldExcludeTargetDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path targetDir = tempDir.resolve("backend/target/classes");
        Files.createDirectories(targetDir);
        Files.writeString(targetDir.resolve("CompiledClass.java"), "// compiled output");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain("target/classes");
        assertThat(result).doesNotContain("compiled output");
    }

    @Test
    void shouldExcludeDistDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path distDir = tempDir.resolve("frontend/dist/browser");
        Files.createDirectories(distDir);
        Files.writeString(distDir.resolve("main.js"), "// bundled output");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain("dist/browser");
        assertThat(result).doesNotContain("bundled output");
    }

    @Test
    void shouldExcludeAngularCacheDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path angularDir = tempDir.resolve("frontend/.angular/cache");
        Files.createDirectories(angularDir);
        Files.writeString(angularDir.resolve("lockfile.json"), "{}");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain(".angular");
    }

    @Test
    void shouldExcludeHarnessDirectory() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path harnessDir = tempDir.resolve("harness/src/main/java");
        Files.createDirectories(harnessDir);
        Files.writeString(harnessDir.resolve("HarnessMain.java"), "// harness code");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain("harness/src");
        assertThat(result).doesNotContain("harness code");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 新增測試：排除 package-lock.json
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldExcludePackageLockJson() throws Exception {
        // Arrange
        createHavanaProjectStructure();
        Path frontendDir = tempDir.resolve("frontend");
        Files.writeString(
                frontendDir.resolve("package-lock.json"),
                "{\"lockfileVersion\": 3, \"packages\": {}}"
        );
        // package.json 本身仍應被掃描
        Files.writeString(
                frontendDir.resolve("package.json"),
                "{\"name\": \"frontend\", \"version\": \"0.0.0\"}"
        );

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result)
                .doesNotContain("package-lock.json")
                .contains("package.json");
    }

    @Test
    void shouldExcludePackageLockJsonInSubdirectory() throws Exception {
        // Arrange：package-lock.json 即使在子目錄中也應被排除
        createHavanaProjectStructure();
        Path subDir = tempDir.resolve("frontend/libs/subpackage");
        Files.createDirectories(subDir);
        Files.writeString(
                subDir.resolve("package-lock.json"),
                "{\"lockfileVersion\": 3}"
        );

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result).doesNotContain("package-lock.json");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 新增測試：Havana 專案根目錄驗證
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldThrowWhenMissingBackendDirectory() throws Exception {
        // Arrange：建立不完整的結構（缺少 backend/）
        Files.createDirectories(tempDir.resolve("frontend"));
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("spec.md"), "# Spec");

        // Act + Assert
        ProjectScanner scanner = new ProjectScanner(tempDir);
        assertThatThrownBy(scanner::scan)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("backend");
    }

    @Test
    void shouldThrowWhenMissingFrontendDirectory() throws Exception {
        // Arrange：缺少 frontend/
        Files.createDirectories(tempDir.resolve("backend"));
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("spec.md"), "# Spec");

        // Act + Assert
        ProjectScanner scanner = new ProjectScanner(tempDir);
        assertThatThrownBy(scanner::scan)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("frontend");
    }

    @Test
    void shouldThrowWhenMissingDocsDirectory() throws Exception {
        // Arrange：缺少 docs/
        Files.createDirectories(tempDir.resolve("backend"));
        Files.createDirectories(tempDir.resolve("frontend"));
        Files.writeString(tempDir.resolve("spec.md"), "# Spec");

        // Act + Assert
        ProjectScanner scanner = new ProjectScanner(tempDir);
        assertThatThrownBy(scanner::scan)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("docs");
    }

    @Test
    void shouldThrowWhenMissingSpecMd() throws Exception {
        // Arrange：缺少 spec.md
        Files.createDirectories(tempDir.resolve("backend"));
        Files.createDirectories(tempDir.resolve("frontend"));
        Files.createDirectories(tempDir.resolve("docs"));
        // 不建立 spec.md

        // Act + Assert
        ProjectScanner scanner = new ProjectScanner(tempDir);
        assertThatThrownBy(scanner::scan)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spec.md");
    }

    @Test
    void shouldThrowWhenRootDoesNotExist() {
        // Arrange：指向不存在的路徑
        Path nonExistent = tempDir.resolve("does-not-exist");

        // Act + Assert
        ProjectScanner scanner = new ProjectScanner(nonExistent);
        assertThatThrownBy(scanner::scan)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Project root not found");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 新增測試：確認合法檔案仍被掃描
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    void shouldStillScanValidFilesAfterExclusions() throws Exception {
        // Arrange
        createHavanaProjectStructure();

        Path backendSrc = tempDir.resolve("backend/src/main/java/com/havana");
        Files.createDirectories(backendSrc);
        Files.writeString(backendSrc.resolve("GameRoom.java"),
                "public class GameRoom {}");

        Path frontendSrc = tempDir.resolve("frontend/src/app");
        Files.createDirectories(frontendSrc);
        Files.writeString(frontendSrc.resolve("app.ts"),
                "export class App {}");

        // 在同一目錄放一個 package-lock.json，確認其他 .json 不受影響
        Path frontendDir = tempDir.resolve("frontend");
        Files.writeString(frontendDir.resolve("package.json"),
                "{\"name\": \"frontend\"}");
        Files.writeString(frontendDir.resolve("package-lock.json"),
                "{\"lockfileVersion\": 3}");

        // 在 target 目錄放一個同名的 .java，確認排除正確
        Path targetSrc = tempDir.resolve("backend/target/classes");
        Files.createDirectories(targetSrc);
        Files.writeString(targetSrc.resolve("GameRoom.java"),
                "// should not appear");

        // Act
        ProjectScanner scanner = new ProjectScanner(tempDir);
        String result = scanner.scan();

        // Assert
        assertThat(result)
                .contains("GameRoom.java")
                .contains("public class GameRoom")
                .contains("app.ts")
                .contains("package.json")
                .doesNotContain("package-lock.json")
                .doesNotContain("// should not appear");
    }
}
