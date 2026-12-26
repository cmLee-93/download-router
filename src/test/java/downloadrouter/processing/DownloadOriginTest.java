package downloadrouter.processing;

import downloadrouter.support.TestFiles;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DownloadOrigin 테스트")
class DownloadOriginTest {

    @TempDir
    Path tempDirectory;

    @Test
    @DisplayName("브라우저가 파일에 남긴 표시에서 받은 사이트를 읽는다")
    void shouldReadSiteFromDownloadedFile() throws Exception {
        Path file = Files.writeString(tempDirectory.resolve("자료.zip"), "content");
        TestFiles.markAsDownloaded(file, "https://cdn.example.org/files/data.zip");

        DownloadOrigin origin = DownloadOrigin.read(file);

        assertTrue(origin.recorded());
        assertEquals("page.example.com", origin.site());
        assertTrue(origin.isFrom("example.com"));
        assertTrue(origin.isFrom("cdn.example.org"));
        assertFalse(origin.isFrom("ample.com"));
    }

    @Test
    @DisplayName("표시가 없는 파일은 출처가 없는 것으로 본다")
    void shouldReturnNoneWithoutMark() throws Exception {
        assertEquals(DownloadOrigin.NONE, DownloadOrigin.read(Files.writeString(tempDirectory.resolve("a.txt"), "a")));
    }

    @Test
    @DisplayName("탐색기로 압축을 푼 파일의 표시는 다운로드로 보지 않는다")
    void shouldIgnoreMarkWithoutHostUrl() {
        DownloadOrigin origin = DownloadOrigin.parse("[ZoneTransfer]\r\nZoneId=3\r\nReferrerUrl=C:\\Downloads\\tool.zip\r\n");

        assertFalse(origin.recorded());
    }

    @Test
    @DisplayName("시크릿 창에서 받은 파일은 사이트를 몰라도 다운로드로 본다")
    void shouldAcceptPrivateDownload() {
        DownloadOrigin origin = DownloadOrigin.parse("[ZoneTransfer]\nZoneId=3\nHostUrl=about:internet\n");

        assertTrue(origin.recorded());
        assertEquals("", origin.site());
    }

    @Test
    @DisplayName("주소에 든 토큰은 남기지 않는다")
    void shouldNotKeepTokens() {
        DownloadOrigin origin = DownloadOrigin.parse("[ZoneTransfer]\nHostUrl=https://user:pw@files.example.com:8443/a.zip?token=secret\n");

        assertEquals("files.example.com", origin.sourceSite());
        assertFalse(origin.toString().contains("secret"));
        assertFalse(origin.toString().contains("pw"));
    }

    @ParameterizedTest
    @CsvSource({
            "https://www.example.com/a?b=c, example.com",
            "Example.com, example.com",
            "blob:https://example.com/1234, example.com",
            "example.com/gallery, example.com",
            "about:internet, ''",
            "file:///C:/a.html, ''"
    })
    @DisplayName("주소를 어떻게 적어도 사이트 이름만 남긴다")
    void shouldNormalizeSite(String address, String expected) {
        assertEquals(expected, DownloadOrigin.siteOf(address));
    }

    @ParameterizedTest
    @CsvSource({
            "tool.zip, tool.exe, true",
            "download?id=3, tool.exe, true",
            "setup.exe, setup.exe, false",
            "tool.zip, readme.txt, true",
            "tool.zip, tool.zip, false",
            "tool.zip, 다른이름.7z, false",
            "download, 보고서.pdf, false"
    })
    @DisplayName("주소의 파일 종류와 비교해 압축을 풀어 나온 파일을 가려낸다")
    void shouldRecognizeExtractedFiles(String urlFileName, String fileName, boolean expected) {
        DownloadOrigin origin = DownloadOrigin.parse("HostUrl=https://example.com/" + urlFileName);

        assertEquals(expected, origin.looksExtracted(fileName));
    }
}
