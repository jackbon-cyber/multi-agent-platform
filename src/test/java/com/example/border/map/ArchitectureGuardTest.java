// d:\myproject\multi-agent-platform\src\test\java\com\example\border\map\ArchitectureGuardTest.java
package com.example.border.map;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 架构守护测试。
 *
 * <p>分层规则写在 ADR-0004 里，但文档不会阻止代码腐化，所以这里把规则变成可执行的断言：
 * 领域层必须是纯 Java，接口层不得绕过应用层直接注入基础设施实现。</p>
 */
@DisplayName("架构分层守护")
class ArchitectureGuardTest {

    /** 源码根目录。测试在工程根下运行，因此用相对路径。 */
    private static final Path SOURCE_ROOT = Path.of("src", "main", "java", "com", "example", "border", "map");

    private static final Pattern SPRING_ANNOTATION = Pattern.compile("@(Component|Service|Repository|Controller|Configuration|Autowired|Bean)\\b");

    private static final Pattern INFRASTRUCTURE_IMPORT = Pattern.compile("^import\\s+com\\.example\\.border\\.map\\.infrastructure\\..*;$");

    @BeforeAll
    static void assertSourceTreeExists() {
        assertThat(SOURCE_ROOT).as("源码根目录必须存在，否则守护测试形同虚设").exists();
    }

    @Test
    @DisplayName("领域层不得出现 Spring 注解")
    void domainLayerHasNoSpringAnnotations() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder("domain")) {
            List<String> lines = Files.readAllLines(file);
            for (int index = 0; index < lines.size(); index++) {
                String line = lines.get(index);
                if (SPRING_ANNOTATION.matcher(line).find()) {
                    violations.add(file + ":" + (index + 1) + " -> " + line.trim());
                }
            }
        }
        assertThat(violations).as("domain 层必须保持纯 Java，不得依赖 Spring").isEmpty();
    }

    @Test
    @DisplayName("接口层不得直接依赖基础设施实现")
    void apiLayerDoesNotImportInfrastructure() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder("api")) {
            List<String> lines = Files.readAllLines(file);
            for (int index = 0; index < lines.size(); index++) {
                String line = lines.get(index);
                if (INFRASTRUCTURE_IMPORT.matcher(line.trim()).matches()) {
                    violations.add(file + ":" + (index + 1) + " -> " + line.trim());
                }
            }
        }
        assertThat(violations).as("api 层只能依赖 application 层，不能跨层拿到仓储实现").isEmpty();
    }

    @Test
    @DisplayName("领域层不得依赖上层包")
    void domainLayerDoesNotDependOnOuterLayers() throws IOException {
        Pattern outerImport = Pattern.compile("^import\\s+com\\.example\\.border\\.map\\.(api|application|infrastructure|config)\\..*;$");
        List<String> violations = new ArrayList<>();
        for (Path file : javaFilesUnder("domain")) {
            List<String> lines = Files.readAllLines(file);
            for (int index = 0; index < lines.size(); index++) {
                String line = lines.get(index).trim();
                if (outerImport.matcher(line).matches()) {
                    violations.add(file + ":" + (index + 1) + " -> " + line);
                }
            }
        }
        assertThat(violations).as("依赖方向只能向内：domain 不得引用外层包").isEmpty();
    }

    private static List<Path> javaFilesUnder(String packageName) throws IOException {
        Path packageRoot = SOURCE_ROOT.resolve(packageName);
        if (!Files.isDirectory(packageRoot)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(packageRoot)) {
            return files.filter(path -> path.toString().endsWith(".java")).toList();
        }
    }
}
