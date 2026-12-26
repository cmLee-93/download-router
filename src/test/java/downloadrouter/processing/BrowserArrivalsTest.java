package downloadrouter.processing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("BrowserArrivals 테스트")
class BrowserArrivalsTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final BrowserArrivals arrivals = new BrowserArrivals();

    @Test
    @DisplayName("임시 파일이 사라진 직후 같은 이름으로 나타난 파일을 브라우저 다운로드로 본다")
    void shouldClaimRenamedDownload() {
        arrivals.temporaryRemoved("자료.zip.crdownload", NOW);

        assertTrue(arrivals.claim("자료.zip", NOW.plusMillis(10)));
    }

    @Test
    @DisplayName("이름이 정해지기 전의 임시 파일은 언어와 관계없이 번호로 알아본다")
    void shouldClaimUnconfirmedDownload() {
        arrivals.temporaryRemoved("확인되지 않음 35304.crdownload", NOW);
        assertTrue(arrivals.claim("자료.zip", NOW));

        arrivals.temporaryRemoved("Unconfirmed 1234.crdownload", NOW);
        assertTrue(arrivals.claim("보고서.pdf", NOW));
    }

    @Test
    @DisplayName("Firefox가 이름 중간에 글자를 넣은 임시 파일도 알아본다")
    void shouldClaimFirefoxDownload() {
        arrivals.temporaryRemoved("보고서.Ab3xYz.pdf.part", NOW);

        assertTrue(arrivals.claim("보고서.pdf", NOW));
    }

    @Test
    @DisplayName("임시 파일 하나로 파일 하나만 인정한다")
    void shouldClaimOnlyOnce() {
        arrivals.temporaryRemoved("자료.zip.crdownload", NOW);

        assertTrue(arrivals.claim("자료.zip", NOW));
        assertFalse(arrivals.claim("자료.zip", NOW));
    }

    @Test
    @DisplayName("다운로드 여러 개가 거의 동시에 끝나도 서로 헷갈리지 않는다")
    void shouldClaimSimultaneousDownloads() {
        arrivals.temporaryRemoved("확인되지 않음 1.crdownload", NOW);
        arrivals.temporaryRemoved("자료.zip.crdownload", NOW);

        assertTrue(arrivals.claim("자료.zip", NOW));
        assertTrue(arrivals.claim("보고서.pdf", NOW));
    }

    @Test
    @DisplayName("임시 파일 없이 나타났거나, 이름이 다르거나, 늦게 나타난 파일은 인정하지 않는다")
    void shouldRejectUnrelatedFiles() {
        assertFalse(arrivals.claim("tool.exe", NOW));

        arrivals.temporaryRemoved("자료.zip.crdownload", NOW);
        assertFalse(arrivals.claim("tool.exe", NOW));
        assertFalse(arrivals.claim("자료.zip", NOW.plusSeconds(3)));
    }
}
