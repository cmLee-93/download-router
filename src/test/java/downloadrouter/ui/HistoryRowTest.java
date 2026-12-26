package downloadrouter.ui;

import downloadrouter.history.RouteRecord;
import downloadrouter.history.RouteState;
import downloadrouter.processing.LeaveReason;
import downloadrouter.transfer.TransferMethod;
import downloadrouter.ui.HistoryRow.CleanupRow;
import downloadrouter.ui.HistoryRow.FileRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.text.Normalizer;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("HistoryRow 테스트")
class HistoryRowTest {

    private final RouteRecord recent = routed("recent", "견적서.xlsx", null, RouteState.KEEPING_ORIGINAL);
    private final RouteRecord first = routed("first", "옛날 만화.zip", "batch", RouteState.COMPLETED);
    private final RouteRecord second = routed("second", "옛날 소설.zip", "batch", RouteState.UNDONE);
    private final RouteRecord extracted = new RouteRecord(
            "extracted", RouteState.LEFT_ALONE, "C:\\Downloads\\tool.exe", null, null,
            1, 1, 1, null, "example.com", LeaveReason.NOT_FROM_BROWSER, null, null
    );
    private final List<RouteRecord> records = List.of(recent, extracted, first, second);

    @Test
    @DisplayName("한꺼번에 정리한 파일은 한 줄로 묶고, 되돌릴 수 있는 수를 센다")
    void shouldGroupCleanup() {
        assertEquals(
                List.of(new FileRow(recent), new CleanupRow("batch", 2, 1, Instant.ofEpochMilli(1))),
                HistoryRow.rowsOf(records, "")
        );
    }

    @Test
    @DisplayName("찾을 때는 묶어 둔 파일과 압축을 풀어 나온 파일도 하나씩 보여 준다")
    void shouldFindEveryFile() {
        assertEquals(List.of(new FileRow(first)), HistoryRow.rowsOf(records, "만화"));
        assertEquals(List.of(new FileRow(extracted)), HistoryRow.rowsOf(records, "TOOL"));
    }

    @Test
    @DisplayName("여러 낱말은 순서와 관계없이 이름, 폴더, 사이트에서 모두 찾는다")
    void shouldMatchAllWords() {
        assertEquals(List.of(new FileRow(second)), HistoryRow.rowsOf(records, "압축파일 소설"));
        assertEquals(List.of(), HistoryRow.rowsOf(records, "소설 견적서"));
        assertEquals(4, HistoryRow.rowsOf(records, "example.com").size());
    }

    @Test
    @DisplayName("자모가 풀린 한글로 저장된 이름도 찾는다")
    void shouldFindDecomposedHangul() {
        RouteRecord decomposed = routed("mac", Normalizer.normalize("설명서.pdf", Normalizer.Form.NFD), null, RouteState.COMPLETED);

        assertEquals(List.of(new FileRow(decomposed)), HistoryRow.rowsOf(List.of(decomposed), "설명서"));
    }

    private static RouteRecord routed(String id, String fileName, String batch, RouteState state) {
        return new RouteRecord(
                id, state, "C:\\Downloads\\" + fileName, "C:\\Downloads\\압축파일\\" + fileName, TransferMethod.HARD_LINK,
                1, 1, 1, "압축 파일", "example.com", null, batch, null
        );
    }
}
