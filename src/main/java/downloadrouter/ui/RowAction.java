package downloadrouter.ui;

import downloadrouter.history.RouteRecord;
import downloadrouter.processing.LeaveReason;

import java.util.List;

/** 목록의 한 줄에서 바로 할 수 있는 일. */
enum RowAction {
    OPEN("열기", Glyph.OPEN),
    REVEAL("폴더에서 보기", Glyph.FOLDER),
    UNDO("원래 자리로 되돌리기", Glyph.UNDO),
    MAKE_RULE("이런 파일의 규칙 만들기", Glyph.ADD);

    private final String text;
    private final Glyph glyph;

    RowAction(String text, Glyph glyph) {
        this.text = text;
        this.glyph = glyph;
    }

    String text() {
        return text;
    }

    Glyph glyph() {
        return glyph;
    }

    static List<RowAction> availableOn(HistoryRow row) {
        return switch (row) {
            case HistoryRow.CleanupRow cleanup -> cleanup.restorable() > 0 ? List.of(UNDO) : List.of();
            case HistoryRow.FileRow file -> availableOn(file.record());
        };
    }

    private static List<RowAction> availableOn(RouteRecord record) {
        if (HistoryRow.isRouted(record)) {
            return List.of(OPEN, REVEAL, UNDO);
        }
        return record.leaveReason() == LeaveReason.NO_RULE ? List.of(OPEN, REVEAL, MAKE_RULE) : List.of(OPEN, REVEAL);
    }
}
