package downloadrouter.transfer;

import downloadrouter.processing.DownloadOrigin;
import downloadrouter.processing.LeaveReason;
import downloadrouter.support.TestFiles;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static com.sun.nio.file.ExtendedOpenOption.NOSHARE_DELETE;
import static com.sun.nio.file.ExtendedOpenOption.NOSHARE_WRITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("FileTransfer 테스트")
class FileTransferTest {

    @TempDir
    Path tempDirectory;

    private final FileTransfer transfer = new FileTransfer();
    private Path source;
    private Path destination;

    @BeforeEach
    void setUp() throws IOException {
        source = Files.writeString(tempDirectory.resolve("자료.zip"), "내용");
        TestFiles.markAsDownloaded(source, "https://example.com/자료.zip");
        destination = tempDirectory.resolve("압축파일");
    }

    @Test
    @DisplayName("같은 드라이브에서는 복사하지 않고 같은 파일을 가리키게 한다")
    void shouldLinkOnSameVolume() throws Exception {
        TransferResult result = transfer.transfer(source, destination);

        assertEquals(new TransferResult(destination.resolve("자료.zip"), TransferMethod.HARD_LINK), result);
        assertTrue(Files.isSameFile(source, result.destination()));
        assertTrue(Files.exists(source), "원래 파일은 그대로 있어야 한다.");
    }

    @Test
    @DisplayName("받자마자 다른 프로그램에서 열어 본 파일도 기다리지 않고 정리한다")
    void shouldLinkFileOpenedByAnotherProgram() throws Exception {
        try (FileChannel ignored = FileChannel.open(source, StandardOpenOption.READ, NOSHARE_WRITE, NOSHARE_DELETE)) {
            assertEquals(TransferMethod.HARD_LINK, transfer.transfer(source, destination).method());
        }
    }

    @Test
    @DisplayName("이미 연결해 둔 파일을 다시 요청하면 새로 만들지 않는다")
    void shouldRecognizeExistingLink() throws Exception {
        TransferResult first = transfer.transfer(source, destination);

        assertEquals(first, transfer.transfer(source, destination));
        assertEquals(1, countFiles(destination));
    }

    @Test
    @DisplayName("이름이 같고 내용이 다른 파일은 덮어쓰지 않고 번호를 붙인다")
    void shouldNumberConflictingName() throws Exception {
        Files.createDirectories(destination);
        Path existing = Files.writeString(destination.resolve("자료.zip"), "먼저 있던 다른 내용");

        TransferResult result = transfer.transfer(source, destination);

        assertEquals("자료 (1).zip", result.destination().getFileName().toString());
        assertEquals("먼저 있던 다른 내용", Files.readString(existing));
    }

    @Test
    @DisplayName("같은 내용을 다시 받으면 하나만 남긴다")
    void shouldReuseIdenticalFile() throws Exception {
        Files.createDirectories(destination);
        Path existing = Files.writeString(destination.resolve("자료.zip"), "내용");
        Path downloadedAgain = Files.writeString(tempDirectory.resolve("자료 (1).zip"), "내용");

        assertEquals(new TransferResult(existing, TransferMethod.ALREADY_THERE), transfer.transfer(source, destination));
        assertEquals(new TransferResult(existing, TransferMethod.ALREADY_THERE), transfer.transfer(downloadedAgain, destination));
        assertEquals(1, countFiles(destination));
    }

    @Test
    @DisplayName("옮기면 경로가 너무 길어지는 파일은 옮기지 않는다")
    void shouldRejectTooLongPath() throws Exception {
        String longName = "가".repeat(250 - tempDirectory.toString().length()) + ".zip";
        Path file = Files.writeString(tempDirectory.resolve(longName), "내용");

        RouteImpossibleException exception = assertThrows(
                RouteImpossibleException.class,
                () -> transfer.transfer(file, tempDirectory.resolve("아주 긴 이름의 폴더"))
        );
        assertEquals(LeaveReason.PATH_TOO_LONG, exception.reason());
    }

    @Test
    @DisplayName("다른 드라이브로는 복사하고 내용과 출처 표시를 유지한다")
    void shouldCopyToOtherVolume() throws Exception {
        Path otherVolume = directoryOnOtherVolume();
        try {
            assertTrue(transfer.needsCopy(source, otherVolume));

            TransferResult result = transfer.transfer(source, otherVolume);

            assertEquals(TransferMethod.COPY, result.method());
            assertEquals("내용", Files.readString(result.destination()));
            assertEquals(Files.getLastModifiedTime(source), Files.getLastModifiedTime(result.destination()));
            assertTrue(DownloadOrigin.read(result.destination()).recorded());
            assertTrue(Files.exists(source), "원래 파일은 그대로 있어야 한다.");
            assertEquals(1, countFiles(otherVolume), "임시 파일이 남으면 안 된다.");
        } finally {
            deleteAll(otherVolume);
        }
    }

    @Test
    @DisplayName("복사하다 꺼져서 남은 임시 파일만 지운다")
    void shouldRemoveOnlyLeftovers() throws Exception {
        Files.createDirectories(destination);
        Files.writeString(destination.resolve("~download-router-123"), "복사하다 만 내용");
        Files.writeString(destination.resolve("소중한 파일.zip"), "내용");

        transfer.removeLeftovers(destination);

        assertEquals(List.of("소중한 파일.zip"), names(destination));
    }

    @Test
    @DisplayName("보낼 드라이브가 없으면 원래 파일을 건드리지 않고 실패한다")
    void shouldFailWithoutDrive() {
        Path missingDrive = missingDrive();

        assertThrows(IOException.class, () -> transfer.transfer(source, missingDrive.resolve("압축파일")));
        assertTrue(Files.exists(source));
        assertFalse(Files.exists(destination));
    }

    private Path directoryOnOtherVolume() throws IOException {
        for (String candidate : List.of(System.getProperty("user.home"), System.getenv("LOCALAPPDATA"), "D:\\", "E:\\")) {
            Path path = Path.of(candidate);
            if (Files.isDirectory(path) && Files.isWritable(path)
                    && !Files.getFileStore(path).equals(Files.getFileStore(tempDirectory))) {
                return Files.createTempDirectory(path, "download-router-test");
            }
        }
        return Assumptions.abort("다른 드라이브가 없어 확인할 수 없습니다.");
    }

    private static Path missingDrive() {
        for (char letter = 'Z'; letter >= 'D'; letter--) {
            Path root = Path.of(letter + ":\\");
            if (Files.notExists(root)) {
                return root;
            }
        }
        return Assumptions.abort("비어 있는 드라이브 문자가 없습니다.");
    }

    private static int countFiles(Path directory) throws IOException {
        return names(directory).size();
    }

    private static List<String> names(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).toList();
        }
    }

    private static void deleteAll(Path directory) throws IOException {
        for (String name : names(directory)) {
            Files.delete(directory.resolve(name));
        }
        Files.delete(directory);
    }
}
