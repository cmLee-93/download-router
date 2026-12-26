package downloadrouter.config;

import downloadrouter.processing.DownloadOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("RoutingRule 테스트")
class RoutingRuleTest {

    private static final DownloadOrigin EXAMPLE = new DownloadOrigin(true, "example.com", "cdn.example.net", "a.zip");

    @Test
    @DisplayName("확장자는 어떻게 적어도 대소문자 구분 없이 비교한다")
    void shouldMatchExtension() {
        RoutingRule rule = RoutingRule.forExtensions("압축", List.of(".ZIP", "*.7z", " rar "), "압축파일");

        assertTrue(rule.matches("자료.zip", DownloadOrigin.NONE));
        assertTrue(rule.matches("자료.7Z", DownloadOrigin.NONE));
        assertTrue(rule.matches("자료.rar", DownloadOrigin.NONE));
        assertFalse(rule.matches("자료zip", DownloadOrigin.NONE));
    }

    @Test
    @DisplayName("같은 확장자라도 받은 사이트로 나눌 수 있다")
    void shouldMatchSite() {
        RoutingRule rule = rule(List.of("zip"), List.of("https://www.example.com/list"), List.of());

        assertTrue(rule.matches("자료.zip", EXAMPLE));
        assertFalse(rule.matches("자료.zip", DownloadOrigin.NONE));
        assertFalse(rule.matches("자료.pdf", EXAMPLE));
    }

    @ParameterizedTest
    @CsvSource({
            "견적, 2026년 견적서.xlsx, true",
            "견적, 계약서.xlsx, false",
            "2026*.xlsx, 2026년 견적서.xlsx, true",
            "2026*.xlsx, 구 2026년 견적서.xlsx, false",
            "IMG_????.jpg, img_0001.jpg, true",
            "(1).[a], 자료 (1).[a].txt, true"
    })
    @DisplayName("이름은 들어 있는 말이나 별표로 찾는다")
    void shouldMatchName(String pattern, String fileName, boolean expected) {
        assertEquals(expected, rule(List.of(), List.of(), List.of(pattern)).matches(fileName, DownloadOrigin.NONE));
    }

    @Test
    @DisplayName("macOS에서 만든 파일처럼 자모가 풀린 한글 이름도 찾는다")
    void shouldMatchDecomposedHangul() {
        String decomposed = Normalizer.normalize("견적서.xlsx", Normalizer.Form.NFD);

        assertTrue(rule(List.of(), List.of(), List.of("견적")).matches(decomposed, DownloadOrigin.NONE));
    }

    @Test
    @DisplayName("꺼 둔 규칙과 조건이 없는 규칙은 어떤 파일에도 맞지 않는다")
    void shouldNotMatchWithoutCondition() {
        assertFalse(rule(List.of(), List.of(), List.of()).matches("자료.zip", EXAMPLE));
        assertFalse(rule(List.of("zip"), List.of(), List.of()).withEnabled(false).matches("자료.zip", EXAMPLE));
    }

    @Test
    @DisplayName("보낼 폴더는 다운로드 폴더 아래일 수도, 다른 드라이브일 수도 있다")
    void shouldResolveDestination() {
        Path downloads = Path.of("C:\\Downloads");

        assertEquals(Path.of("C:\\Downloads\\pdf"), RoutingRule.forExtensions("", List.of("pdf"), "pdf").destinationIn(downloads));
        assertEquals(Path.of("D:\\문서"), RoutingRule.forExtensions("", List.of("pdf"), "D:\\문서").destinationIn(downloads));
    }

    private static RoutingRule rule(List<String> extensions, List<String> sites, List<String> namePatterns) {
        return new RoutingRule("규칙", true, extensions, sites, namePatterns, "폴더", false);
    }
}
