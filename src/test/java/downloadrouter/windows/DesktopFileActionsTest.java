package downloadrouter.windows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@DisplayName("DesktopFileActions 테스트")
class DesktopFileActionsTest {

    @TempDir
    Path tempDirectory;

    @Test
    @DisplayName("경로가 너무 길어 휴지통이 받을 수 없는 파일은 건드리지 않는다")
    void shouldNotTrashTooLongPath() throws Exception {
        Path directory = Files.createDirectories(tempDirectory.resolve("긴 이름".repeat(40)).resolve("긴 이름".repeat(40)));
        Path file = Files.writeString(directory.resolve("자료.zip"), "내용");

        assertFalse(new DesktopFileActions().moveToTrash(file));
        assertEquals("내용", Files.readString(file));
    }
}
