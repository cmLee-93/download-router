package downloadrouter.processing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("FileNames 테스트")
class FileNamesTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "영화.mkv.crdownload", "확인되지 않음 35304.CRDOWNLOAD", "자료.zip.part", "~$보고서.docx", "~WRD0001.tmp", "~download-router-abc"
    })
    @DisplayName("받는 중이거나 편집기가 잠깐 만든 파일을 알아본다")
    void shouldRecognizeTemporaryFiles(String fileName) {
        assertTrue(FileNames.isTemporary(fileName));
    }

    @Test
    @DisplayName("임시 확장자가 이름 중간에 있을 뿐이면 일반 파일로 본다")
    void shouldAcceptTemporaryExtensionInsideName() {
        assertFalse(FileNames.isTemporary("설명.part.txt"));
    }

    @ParameterizedTest
    @CsvSource({
            "보고서.pdf, 보고서 (2).pdf",
            "소스.tar.gz, 소스 (2).tar.gz",
            "버전 1.2 안내, 버전 1.2 안내 (2)",
            ".gitignore, .gitignore (2)"
    })
    @DisplayName("확장자 앞에 번호를 붙인다")
    void shouldNumberBeforeExtension(String fileName, String expected) {
        assertEquals(expected, FileNames.numbered(fileName, 2));
    }

    @ParameterizedTest
    @CsvSource({
            "자료 (1).torrent, 자료.torrent",
            "소스 (12).tar.gz, 소스.tar.gz",
            "만화 (2024).zip, 만화 (2024).zip",
            "자료.zip, 자료.zip"
    })
    @DisplayName("브라우저가 붙인 번호만 뗀다")
    void shouldRemoveOnlyBrowserNumber(String fileName, String expected) {
        assertEquals(expected, FileNames.withoutNumber(fileName));
    }
}
