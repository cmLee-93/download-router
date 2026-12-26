package downloadrouter.transfer;

import downloadrouter.processing.LeaveReason;
import downloadrouter.processing.FileNames;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Set;
import java.util.UUID;

/**
 * 원래 파일을 그대로 둔 채 목적지에도 같은 파일을 만든다. 원래 파일을 지우는 일은 하지 않는다.
 */
public final class FileTransfer {

    /** 이보다 긴 경로는 열지 못하는 프로그램이 많다. */
    private static final int MAX_PATH_LENGTH = 259;
    private static final int MAX_NUMBER = 999;
    private static final int BUFFER_SIZE = 1024 * 1024;
    private static final long FREE_SPACE_MARGIN = 100L * 1024 * 1024;
    private static final Set<String> LINKABLE_FILE_SYSTEMS = Set.of("NTFS", "ReFS");

    /** 하드 링크를 쓸 수 없어 실제로 복사해야 하면 true. 복사는 오래 걸릴 수 있어 부르는 쪽에서 미리 알아야 한다. */
    public boolean needsCopy(Path source, Path directory) throws IOException {
        FileStore sourceStore = Files.getFileStore(source);
        FileStore targetStore = Files.getFileStore(nearestExisting(directory));
        return !sourceStore.equals(targetStore) || !LINKABLE_FILE_SYSTEMS.contains(sourceStore.type());
    }

    public TransferResult transfer(Path source, Path directory) throws IOException {
        return transfer(source, directory, source.getFileName().toString());
    }

    public TransferResult transfer(Path source, Path directory, String fileName) throws IOException {
        boolean copy = needsCopy(source, directory);
        Files.createDirectories(directory);

        // "파일 (1).zip"을 받았는데 같은 내용의 "파일.zip"이 이미 정리되어 있으면 새로 만들지 않는다.
        Path unnumbered = directory.resolve(FileNames.withoutNumber(fileName));
        if (!unnumbered.equals(directory.resolve(fileName)) && hasSameContent(source, unnumbered)) {
            return new TransferResult(unnumbered, TransferMethod.ALREADY_THERE);
        }

        for (int number = 0; number <= MAX_NUMBER; number++) {
            Path target = directory.resolve(number == 0 ? fileName : FileNames.numbered(fileName, number));
            if (target.toString().length() > MAX_PATH_LENGTH) {
                throw new RouteImpossibleException(LeaveReason.PATH_TOO_LONG);
            }

            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isSameFile(source, target)) {
                    return new TransferResult(target, TransferMethod.HARD_LINK);
                }
                if (hasSameContent(source, target)) {
                    return new TransferResult(target, TransferMethod.ALREADY_THERE);
                }
                continue;
            }

            try {
                if (copy) {
                    copyAndVerify(source, target);
                    return new TransferResult(target, TransferMethod.COPY);
                }
                Files.createLink(target, source);
                return new TransferResult(target, TransferMethod.HARD_LINK);
            } catch (FileAlreadyExistsException e) {
                // 확인한 직후에 다른 프로그램이 같은 이름을 만들었다. 다음 번호로 넘어간다.
            }
        }
        throw new IOException("같은 이름의 파일이 너무 많습니다: " + fileName);
    }

    /** 지난번에 복사하다 꺼져서 남은 임시 파일을 지운다. */
    public void removeLeftovers(Path directory) throws IOException {
        if (Files.notExists(directory)) {
            return;
        }
        try (DirectoryStream<Path> leftovers =
                     Files.newDirectoryStream(directory, FileNames.ROUTER_TEMPORARY_PREFIX + "*")) {
            for (Path leftover : leftovers) {
                Files.deleteIfExists(leftover);
            }
        }
    }

    public static boolean hasSameContent(Path first, Path second) throws IOException {
        return Files.isRegularFile(second, LinkOption.NOFOLLOW_LINKS)
                && Files.size(first) == Files.size(second)
                && Files.mismatch(first, second) == -1;
    }

    /**
     * 임시 이름으로 복사하고, 원본과 내용이 같은지 확인한 뒤에만 최종 이름을 붙인다.
     * Files.copy는 Windows의 복사 기능을 쓰므로 "인터넷에서 받은 파일" 표시도 함께 복사된다.
     */
    private void copyAndVerify(Path source, Path target) throws IOException {
        long size = Files.size(source);
        if (Files.getFileStore(target.getParent()).getUsableSpace() < size + FREE_SPACE_MARGIN) {
            throw new IOException("보낼 드라이브에 남은 공간이 부족합니다: " + target.getRoot());
        }

        Path temporary = target.resolveSibling(FileNames.ROUTER_TEMPORARY_PREFIX + UUID.randomUUID());
        try {
            Files.copy(source, temporary);
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }

            if (Files.size(temporary) != size || !MessageDigest.isEqual(sha256(source), sha256(temporary))) {
                throw new IOException("복사한 파일이 원본과 달라 정리를 취소했습니다: " + source.getFileName());
            }
            Files.move(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Path nearestExisting(Path directory) throws IOException {
        for (Path path = directory.toAbsolutePath(); path != null; path = path.getParent()) {
            if (Files.isDirectory(path)) {
                return path;
            }
        }
        throw new IOException("보낼 폴더의 드라이브를 찾을 수 없습니다: " + directory);
    }

    private static byte[] sha256(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[BUFFER_SIZE];
            for (int read = input.read(buffer); read >= 0; read = input.read(buffer)) {
                digest.update(buffer, 0, read);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new UncheckedIOException(new IOException(e));
        }
    }
}
