package downloadrouter.ui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Texts 테스트")
class TextsTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 3, 1, 9, 30, 0, 0, ZoneId.of("Asia/Seoul"));

    @ParameterizedTest
    @CsvSource({
            "2026-03-01T09:29:30, 방금",
            "2026-03-01T09:31:00, 방금",
            "2026-03-01T08:45:00, 45분 전",
            "2026-03-01T00:10:00, 오늘 00:10",
            "2026-02-28T23:50:00, 어제 23:50",
            "2026-02-27T23:50:00, 2월 27일",
            "2025-12-31T10:00:00, 2025년 12월 31일"
    })
    @DisplayName("최근 일은 얼마나 지났는지로, 오래된 일은 날짜로 적는다")
    void shouldDescribeTime(LocalDateTime time, String expected) {
        assertEquals(expected, Texts.time(time.atZone(NOW.getZone()).toInstant(), NOW));
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0 KB",
            "1, 1 KB",
            "204800, 200 KB",
            "1572864, 1.5 MB",
            "157286400, 150 MB",
            "5583457484, 5.2 GB"
    })
    @DisplayName("크기는 읽기 쉬운 단위로 적는다")
    void shouldDescribeSize(long bytes, String expected) {
        assertEquals(expected, Texts.size(bytes));
    }

    @Test
    @DisplayName("다운로드 폴더 아래의 폴더는 이름만 적는다")
    void shouldShortenFolder() {
        Path downloads = Path.of("C:\\Downloads");

        assertEquals("압축파일", Texts.folder(downloads.resolve("압축파일"), downloads));
        assertEquals("다운로드 폴더", Texts.folder(downloads, downloads));
        assertEquals("D:\\문서", Texts.folder(Path.of("D:\\문서"), downloads));
    }
}
