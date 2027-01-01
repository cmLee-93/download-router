package downloadrouter.transfer;

import downloadrouter.history.RouteRecord;
import downloadrouter.history.RouteState;
import downloadrouter.support.RecordingFileActions;
import downloadrouter.support.TestFiles;
import downloadrouter.windows.FsutilLinkFinder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("OriginalKeeper 테스트")
class OriginalKeeperTest {

    @TempDir
    Path tempDirectory;

    private final FileTransfer transfer = new FileTransfer();
    private RecordingFileActions fileActions;
    private OriginalKeeper keeper;
    private Path original;
    private Path routed;
    private RouteRecord record;

    @BeforeEach
    void setUp() throws IOException {
        fileActions = new RecordingFileActions(tempDirectory.resolve("휴지통"));
        keeper = new OriginalKeeper(transfer, fileActions, new FsutilLinkFinder(), Clock.systemUTC());
        original = Files.writeString(tempDirectory.resolve("보고서 ・ é.xlsx"), "처음 내용");
        TransferResult result = transfer.transfer(original, tempDirectory.resolve("문서"));
        routed = result.destination();
        record = RouteRecord.routed(original, result, "문서", "example.com", null, Instant.now());
    }

    @Test
    @DisplayName("시간이 지나면 원래 위치에서만 지우고 정리된 파일은 남긴다")
    void shouldRemoveOnlyOriginalName() throws Exception {
        RouteRecord settled = keeper.settle(record);

        assertEquals(RouteState.COMPLETED, settled.state());
        assertFalse(Files.exists(original));
        assertEquals("처음 내용", Files.readString(routed));
    }

    @Test
    @DisplayName("원래 파일을 오피스처럼 고쳐 저장했으면 고친 내용이 정리된 파일에 남는다")
    void shouldKeepEditedOriginal() throws Exception {
        TestFiles.saveLikeOffice(original, "고친 내용");

        RouteRecord synced = keeper.settle(record);

        assertEquals(RouteState.KEEPING_ORIGINAL, synced.state());
        assertEquals("고친 내용", Files.readString(routed));
        assertEquals(List.of("처음 내용"), fileActions.trashedContents());

        assertEquals(RouteState.COMPLETED, keeper.settle(synced).state());
        assertFalse(Files.exists(original));
        assertEquals("고친 내용", Files.readString(routed));
    }

    @Test
    @DisplayName("정리된 파일을 고쳐 저장했으면 옛 내용만 휴지통으로 보낸다")
    void shouldKeepEditedRouted() throws Exception {
        TestFiles.saveLikeOffice(routed, "고친 내용");

        keeper.settle(record);

        assertFalse(Files.exists(original));
        assertEquals("고친 내용", Files.readString(routed));
        assertEquals(List.of("처음 내용"), fileActions.trashedContents());
    }

    @Test
    @DisplayName("양쪽을 따로 고쳤으면 둘 다 남긴다")
    void shouldKeepBothWhenBothEdited() throws Exception {
        TestFiles.saveLikeOffice(original, "원래 위치에서 고친 내용");
        TestFiles.saveLikeOffice(routed, "정리된 곳에서 고친 내용");

        RouteRecord synced = keeper.settle(record);

        assertEquals("정리된 곳에서 고친 내용", Files.readString(routed));
        assertEquals("원래 위치에서 고친 내용", Files.readString(synced.destinationPath()));
        assertTrue(fileActions.trashedContents().isEmpty());
    }

    @Test
    @DisplayName("정리된 파일이 지워졌으면 하나 남은 원래 파일은 지우지 않는다")
    void shouldNotDeleteLastCopy() throws Exception {
        Files.delete(routed);

        RouteRecord settled = keeper.settle(record);

        assertEquals(RouteState.ORIGINAL_LEFT, settled.state());
        assertEquals("처음 내용", Files.readString(original));
    }

    @Test
    @DisplayName("정리된 파일을 다른 폴더로 옮겼으면 그 위치를 따라가고 원래 파일을 지운다")
    void shouldFollowMovedRouted() throws Exception {
        Path moved = Files.move(routed, Files.createDirectory(tempDirectory.resolve("업무")).resolve("새 이름.xlsx"));

        RouteRecord settled = keeper.settle(record);

        assertEquals(moved, settled.destinationPath());
        assertFalse(Files.exists(original));
        assertEquals("처음 내용", Files.readString(moved));
    }

    @Test
    @DisplayName("원래 파일을 직접 다른 폴더로 옮겼으면 정리된 폴더에 중복으로 남기지 않는다")
    void shouldFollowMovedOriginal() throws Exception {
        Path moved = Files.move(original, Files.createDirectory(tempDirectory.resolve("업무")).resolve("보고서.xlsx"));

        RouteRecord settled = keeper.settle(record);

        assertEquals(moved, settled.destinationPath());
        assertFalse(Files.exists(routed));
        assertEquals("처음 내용", Files.readString(moved));
    }

    @Test
    @DisplayName("원래 위치에서 이름을 바꾸면 정리된 파일도 같은 이름이 된다")
    void shouldFollowRenamedOriginal() throws Exception {
        Path renamed = Files.move(original, original.resolveSibling("최종 보고서.xlsx"));

        RouteRecord followed = keeper.settle(record);

        assertEquals(RouteState.KEEPING_ORIGINAL, followed.state());
        assertEquals(renamed, followed.sourcePath());
        assertEquals("최종 보고서.xlsx", followed.destinationPath().getFileName().toString());
        assertTrue(Files.isSameFile(renamed, followed.destinationPath()));
        assertFalse(Files.exists(routed));
    }

    @Test
    @DisplayName("원래 파일을 완전히 지웠으면 정리된 파일은 남긴다")
    void shouldKeepRoutedWhenOriginalDeleted() throws Exception {
        Files.delete(original);

        assertEquals(RouteState.COMPLETED, keeper.settle(record).state());
        assertEquals("처음 내용", Files.readString(routed));
    }

    @Test
    @DisplayName("다른 프로그램이 원래 파일을 쓰고 있으면 아무것도 바꾸지 않고 다음으로 미룬다")
    void shouldWaitWhileInUse() throws Exception {
        try (FileChannel ignored = FileChannel.open(original, StandardOpenOption.READ, NOSHARE_DELETE)) {
            assertThrows(IOException.class, () -> keeper.settle(record));
        }

        assertTrue(Files.exists(original));
        assertTrue(Files.exists(routed));
        assertEquals(RouteState.COMPLETED, keeper.settle(record).state());
    }

    @Test
    @DisplayName("원래 위치에 남아 있는 동안 되돌리면 정리된 이름만 지운다")
    void shouldUndoWhileKeeping() throws Exception {
        RouteRecord undone = keeper.undo(record);

        assertEquals(RouteState.UNDONE, undone.state());
        assertEquals("처음 내용", Files.readString(original));
        assertFalse(Files.exists(routed));
    }

    @Test
    @DisplayName("정리가 끝난 뒤에 되돌리면 원래 위치와 이름으로 돌아온다")
    void shouldUndoAfterCompletion() throws Exception {
        RouteRecord undone = keeper.undo(keeper.settle(record));

        assertEquals(original, undone.sourcePath());
        assertEquals("처음 내용", Files.readString(original));
        assertFalse(Files.exists(routed));
    }

    @Test
    @DisplayName("되돌릴 자리에 다른 파일이 생겼으면 덮어쓰지 않는다")
    void shouldNotOverwriteOnUndo() throws Exception {
        RouteRecord settled = keeper.settle(record);
        Files.writeString(original, "그사이 새로 받은 파일");

        RouteRecord undone = keeper.undo(settled);

        assertEquals("그사이 새로 받은 파일", Files.readString(original));
        assertEquals("처음 내용", Files.readString(undone.sourcePath()));
    }

    @Test
    @DisplayName("정리된 파일이 없으면 되돌릴 수 없다고 알린다")
    void shouldReportMissingFileOnUndo() throws Exception {
        RouteRecord settled = keeper.settle(record);
        Files.delete(routed);

        assertThrows(NoSuchFileException.class, () -> keeper.undo(settled));
    }

    @Test
    @DisplayName("똑같은 파일이 이미 있으면 새로 받은 쪽은 지우지 않고 휴지통으로 보낸다")
    void shouldTrashDuplicate() throws Exception {
        RouteRecord duplicate = downloadAgain();

        RouteRecord settled = keeper.settle(duplicate);

        assertEquals(RouteState.COMPLETED, settled.state());
        assertFalse(Files.exists(duplicate.sourcePath()));
        assertEquals(List.of("똑같은 내용"), fileActions.trashedContents());
        assertEquals("똑같은 내용", Files.readString(duplicate.destinationPath()));
    }

    @Test
    @DisplayName("휴지통으로 보낼 수 없으면 똑같은 파일이라도 그대로 둔다")
    void shouldKeepDuplicateWithoutTrash() throws Exception {
        RouteRecord duplicate = downloadAgain();
        Path notDirectory = Files.createFile(tempDirectory.resolve("휴지통이 될 수 없는 파일"));
        OriginalKeeper keeperWithoutTrash = new OriginalKeeper(
                transfer, new RecordingFileActions(notDirectory), new FsutilLinkFinder(), Clock.systemUTC()
        );

        RouteRecord settled = keeperWithoutTrash.settle(duplicate);

        assertEquals(RouteState.ORIGINAL_LEFT, settled.state());
        assertEquals("똑같은 내용", Files.readString(duplicate.sourcePath()));
        assertEquals("똑같은 내용", Files.readString(duplicate.destinationPath()));
    }

    @Test
    @DisplayName("다른 드라이브로 옮긴 파일은 확인한 사본이 있으므로 휴지통을 거치지 않고 지운다")
    void shouldDeleteOriginalOfVerifiedCopy() throws Exception {
        Path source = Files.writeString(tempDirectory.resolve("큰 파일.zip"), "내용");
        Path copy = Files.copy(source, tempDirectory.resolve("다른 드라이브의 사본.zip"), StandardCopyOption.COPY_ATTRIBUTES);
        TransferResult result = new TransferResult(copy, TransferMethod.COPY);

        RouteRecord settled = keeper.settle(RouteRecord.routed(source, result, "압축 파일", "", null, Instant.now()));

        assertEquals(RouteState.COMPLETED, settled.state());
        assertFalse(Files.exists(source));
        assertEquals(List.of(), fileActions.trashedContents());
    }

    @Test
    @DisplayName("다른 드라이브로 복사한 뒤 원래 파일의 내용만 바뀌고 크기와 수정 시각이 그대로여도 둘 다 남긴다")
    void shouldKeepBothWhenOriginalChangedWithSameSizeAndTime() throws Exception {
        RouteRecord copied = copyToOtherDrive("ABCD");
        editKeepingTime(copied.sourcePath(), "WXYZ");

        RouteRecord settled = keeper.settle(copied);

        assertEquals(RouteState.ORIGINAL_LEFT, settled.state());
        assertEquals("WXYZ", Files.readString(copied.sourcePath()));
        assertEquals("ABCD", Files.readString(copied.destinationPath()));
        assertEquals(List.of(), fileActions.trashedContents());
    }

    @Test
    @DisplayName("다른 드라이브의 사본 쪽 내용만 바뀌고 크기와 수정 시각이 그대로여도 둘 다 남긴다")
    void shouldKeepBothWhenCopyChangedWithSameSizeAndTime() throws Exception {
        RouteRecord copied = copyToOtherDrive("ABCD");
        editKeepingTime(copied.destinationPath(), "WXYZ");

        RouteRecord settled = keeper.settle(copied);

        assertEquals(RouteState.ORIGINAL_LEFT, settled.state());
        assertEquals("ABCD", Files.readString(copied.sourcePath()));
        assertEquals("WXYZ", Files.readString(copied.destinationPath()));
        assertEquals(List.of(), fileActions.trashedContents());
    }

    @Test
    @DisplayName("같은 내용이 이미 있던 경우, 되돌려도 먼저 있던 파일은 지우지 않는다")
    void shouldKeepPreexistingFileOnUndo() throws Exception {
        RouteRecord duplicate = downloadAgain();

        RouteRecord undone = keeper.undo(keeper.settle(duplicate));

        assertEquals("똑같은 내용", Files.readString(duplicate.destinationPath()));
        assertEquals("똑같은 내용", Files.readString(undone.sourcePath()));
    }

    /** 드라이브가 하나뿐인 PC에서도 확인할 수 있도록, 다른 드라이브로 복사한 것과 같은 상태를 만든다. */
    private RouteRecord copyToOtherDrive(String content) throws IOException {
        Path source = Files.writeString(tempDirectory.resolve("보관함.bin"), content);
        Path copy = Files.copy(source, tempDirectory.resolve("다른 드라이브의 보관함.bin"), StandardCopyOption.COPY_ATTRIBUTES);
        return RouteRecord.routed(source, new TransferResult(copy, TransferMethod.COPY), "보관", "", null, Instant.now());
    }

    /** 수정 시각을 되돌려 놓는 프로그램처럼 저장한다. */
    private static void editKeepingTime(Path file, String content) throws IOException {
        FileTime time = Files.getLastModifiedTime(file);
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, time);
    }

    /** 정리된 폴더에 이미 있는 것과 똑같은 파일을 한 번 더 받는다. */
    private RouteRecord downloadAgain() throws IOException {
        Path again = Files.writeString(tempDirectory.resolve("또 받음.xlsx"), "똑같은 내용");
        Files.writeString(routed.resolveSibling("또 받음.xlsx"), "똑같은 내용");
        TransferResult result = transfer.transfer(again, routed.getParent());
        assertEquals(TransferMethod.ALREADY_THERE, result.method());
        return RouteRecord.routed(again, result, "문서", "", null, Instant.now());
    }
}
