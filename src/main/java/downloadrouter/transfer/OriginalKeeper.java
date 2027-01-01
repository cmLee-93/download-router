package downloadrouter.transfer;

import downloadrouter.history.RouteRecord;
import downloadrouter.windows.FileActions;
import downloadrouter.windows.LinkFinder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;

/**
 * 정리한 뒤에도 원래 위치에 잠시 남겨 둔 파일을 책임진다.
 * 같은 내용이 다른 곳에 확실히 있을 때만 원래 파일을 지운다. 조금이라도 다르면 남기거나 휴지통으로 보낸다.
 */
public final class OriginalKeeper {

    private final FileTransfer transfer;
    private final FileActions fileActions;
    private final LinkFinder linkFinder;
    private final Clock clock;

    public OriginalKeeper(FileTransfer transfer, FileActions fileActions, LinkFinder linkFinder, Clock clock) {
        this.transfer = transfer;
        this.fileActions = fileActions;
        this.linkFinder = linkFinder;
        this.clock = clock;
    }

    /**
     * 남겨 두는 시간이 끝났거나 두 파일 중 하나가 사라졌을 때 마무리한다.
     * 다른 프로그램이 파일을 쓰고 있으면 예외가 나며, 아무것도 바뀌지 않는다.
     */
    public RouteRecord settle(RouteRecord record) throws IOException {
        Path original = record.sourcePath();
        Path routed = record.destinationPath();
        requireDrive(original);
        requireDrive(routed);

        boolean originalExists = exists(original);
        boolean routedExists = exists(routed);

        if (!originalExists) {
            return routedExists ? followMovedOriginal(record) : record.completed("지웠거나 다른 곳으로 옮긴 파일");
        }
        if (!routedExists) {
            return followMovedRouted(record);
        }
        if (Files.isSameFile(original, routed)) {
            Files.delete(original);
            return record.completed(record.note());
        }
        return settleDifferentFiles(record);
    }

    /**
     * 원래 위치의 파일을 고쳐 저장했을 때 정리된 파일에도 반영한다.
     * 많은 편집기가 새 파일을 만들어 바꿔치기하는 방식으로 저장하므로, 그 순간 두 경로는 서로 다른 파일이 된다.
     */
    public RouteRecord syncEdited(RouteRecord record) throws IOException {
        Path original = record.sourcePath();
        Path routed = record.destinationPath();
        boolean routedExists = exists(routed);

        if (routedExists && Files.isSameFile(original, routed)) {
            return record;
        }

        // 정리된 쪽이 그대로라면 옛 버전이니 휴지통으로 보낸다. 그쪽도 따로 고쳤다면 둘 다 남긴다.
        if (routedExists && record.describes(routed)) {
            fileActions.moveToTrash(routed);
        }
        TransferResult result = transfer.transfer(original, routed.getParent(), routed.getFileName().toString());
        return record.rerouted(original, result, clock.instant(), "고쳐 저장한 내용을 반영함");
    }

    /** 정리하기 전 상태로 되돌린다. */
    public RouteRecord undo(RouteRecord record) throws IOException {
        Path original = record.sourcePath();
        Path routed = record.destinationPath();
        boolean originalExists = exists(original);
        boolean routedExists = exists(routed);

        if (originalExists && (!routedExists || record.method() == TransferMethod.ALREADY_THERE)) {
            return record.undone(original);
        }
        if (!routedExists) {
            throw new NoSuchFileException(routed.toString(), null, "정리된 파일이 그 자리에 없습니다.");
        }
        if (originalExists && (Files.isSameFile(original, routed) || FileTransfer.hasSameContent(original, routed))) {
            Files.delete(routed);
            return record.undone(original);
        }

        // 원래 위치가 비었으면 그 이름으로, 다른 파일이 있으면 번호를 붙여 돌려놓는다.
        TransferResult restored = transfer.transfer(routed, original.getParent(), original.getFileName().toString());
        if (record.method() != TransferMethod.ALREADY_THERE) {
            Files.delete(routed);
        }
        return record.undone(restored.destination());
    }

    /** 원래 파일이 사라졌다. 사용자가 다른 폴더로 옮긴 것이라면 그 위치를 따르고, 정리된 폴더에 남은 이름은 지운다. */
    private RouteRecord followMovedOriginal(RouteRecord record) throws IOException {
        Path routed = record.destinationPath();
        if (record.method() == TransferMethod.HARD_LINK) {
            Optional<Path> movedTo = findOtherName(routed, record.sourcePath());
            if (movedTo.isPresent() && movedTo.get().getParent().equals(record.sourcePath().getParent())) {
                return followRenamedOriginal(record, movedTo.get());
            }
            if (movedTo.isPresent()) {
                Files.delete(routed);
                return record.completedAt(movedTo.get(), "직접 옮긴 위치를 따름");
            }
        }
        return record.completed(record.note());
    }

    /** 원래 위치에서 이름만 바꿨다. 정리된 파일도 같은 이름으로 바꾼다. */
    private RouteRecord followRenamedOriginal(RouteRecord record, Path renamed) throws IOException {
        Path routed = record.destinationPath();
        Path target = routed.resolveSibling(renamed.getFileName());
        if (exists(target)) {
            return record.renamed(renamed, routed);
        }
        Files.move(routed, target);
        return record.renamed(renamed, target);
    }

    /** 정리된 파일이 사라졌다. 다른 곳으로 옮긴 것을 확인했을 때만 원래 파일을 지운다. */
    private RouteRecord followMovedRouted(RouteRecord record) throws IOException {
        Path original = record.sourcePath();
        if (record.method() == TransferMethod.HARD_LINK) {
            Optional<Path> movedTo = findOtherName(original, record.destinationPath());
            if (movedTo.isPresent()) {
                Files.delete(original);
                return record.completedAt(movedTo.get(), "직접 옮긴 위치를 따름");
            }
        }
        return record.originalLeft("정리된 파일이 없어져 원래 파일을 남겨 둠");
    }

    private RouteRecord settleDifferentFiles(RouteRecord record) throws IOException {
        Path original = record.sourcePath();
        Path routed = record.destinationPath();

        // 수정 시각을 그대로 두고 저장하는 프로그램도 있다. 큰 파일이라도 지우기 전에는 내용을 직접 비교한다.
        if (FileTransfer.hasSameContent(original, routed)) {
            if (record.method() != TransferMethod.COPY) {
                return trashDuplicate(record);
            }
            Files.delete(original);
            return record.completed(record.note());
        }
        if (!record.describes(original)) {
            return syncEdited(record);
        }
        if (record.describes(routed)) {
            // 내용은 다른데 크기와 수정 시각은 둘 다 그대로라, 어느 쪽을 고쳤는지 알 수 없다.
            return record.originalLeft("정리된 파일과 내용이 달라 원래 파일도 남겨 둠");
        }

        // 정리된 쪽을 고친 경우다. 원래 위치에는 고치기 전 내용이 남아 있다.
        return fileActions.moveToTrash(original)
                ? record.completed("정리된 파일을 고쳐서 이전 내용은 휴지통으로 보냄")
                : record.originalLeft("정리된 파일과 내용이 달라 원래 파일도 남겨 둠");
    }

    /** 직접 만든 사본이 아니라 따로 있던 똑같은 파일이다. 말없이 지우지 않고 휴지통으로 보낸다. */
    private RouteRecord trashDuplicate(RouteRecord record) {
        return fileActions.moveToTrash(record.sourcePath())
                ? record.completed("똑같은 파일이 이미 있어 휴지통으로 보냄")
                : record.originalLeft("똑같은 파일이 이미 있지만 휴지통으로 보낼 수 없어 남겨 둠");
    }

    private Optional<Path> findOtherName(Path existing, Path vanished) throws IOException {
        for (Path name : linkFinder.namesOf(existing)) {
            if (!name.equals(existing) && !name.equals(vanished)
                    && !isInRecycleBin(name) && exists(name) && Files.isSameFile(existing, name)) {
                return Optional.of(name);
            }
        }
        return Optional.empty();
    }

    private static boolean isInRecycleBin(Path path) {
        return path.toString().toLowerCase(Locale.ROOT).contains("\\$recycle.bin\\");
    }

    private static boolean exists(Path path) {
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS);
    }

    /** 드라이브가 잠시 빠진 것을 파일이 지워진 것으로 착각하지 않게 한다. */
    private static void requireDrive(Path path) throws IOException {
        if (!Files.isDirectory(path.getRoot())) {
            throw new IOException("드라이브를 찾을 수 없습니다: " + path.getRoot());
        }
    }
}
