package downloadrouter.history;

import downloadrouter.processing.LeaveReason;
import downloadrouter.transfer.TransferMethod;
import downloadrouter.transfer.TransferResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.UUID;

/**
 * 파일 하나를 어떻게 처리했는지에 대한 기록.
 * size와 modifiedAt은 처리한 순간의 원래 파일 상태이며, 나중에 파일이 바뀌었는지 비교하는 기준이 된다.
 */
public record RouteRecord(
        String id,
        RouteState state,
        String source,
        String destination,
        TransferMethod method,
        long size,
        long modifiedAt,
        long routedAt,
        String rule,
        String site,
        LeaveReason leaveReason,
        String batch,
        String note
) {

    public static RouteRecord routed(Path source, TransferResult result, String rule, String site, String batch, Instant now)
            throws IOException {
        BasicFileAttributes attributes = attributesOf(source);
        return new RouteRecord(
                UUID.randomUUID().toString(), RouteState.KEEPING_ORIGINAL,
                source.toString(), result.destination().toString(), result.method(),
                attributes.size(), attributes.lastModifiedTime().toMillis(), now.toEpochMilli(),
                rule, site, null, batch, null
        );
    }

    public static RouteRecord leftAlone(Path source, LeaveReason reason, String site, Instant now) throws IOException {
        BasicFileAttributes attributes = attributesOf(source);
        return new RouteRecord(
                UUID.randomUUID().toString(), RouteState.LEFT_ALONE,
                source.toString(), null, null,
                attributes.size(), attributes.lastModifiedTime().toMillis(), now.toEpochMilli(),
                null, site, reason, null, null
        );
    }

    public static RouteRecord failed(Path source, String rule, String site, String reason, Instant now) throws IOException {
        BasicFileAttributes attributes = attributesOf(source);
        return new RouteRecord(
                UUID.randomUUID().toString(), RouteState.FAILED,
                source.toString(), null, null,
                attributes.size(), attributes.lastModifiedTime().toMillis(), now.toEpochMilli(),
                rule, site, null, null, reason
        );
    }

    public Path sourcePath() {
        return Path.of(source);
    }

    public Path destinationPath() {
        return destination == null ? null : Path.of(destination);
    }

    /** 화면에 보여 줄 파일 이름. 정리하면서 번호가 붙었다면 붙은 이름을 쓴다. */
    public String fileName() {
        return (destination == null ? sourcePath() : destinationPath()).getFileName().toString();
    }

    /** 지금 파일이 있는 곳. */
    public Path currentPath() {
        return switch (state) {
            case KEEPING_ORIGINAL, COMPLETED -> destinationPath();
            case ORIGINAL_LEFT, LEFT_ALONE, UNDONE, FAILED -> sourcePath();
        };
    }

    public Instant routedTime() {
        return Instant.ofEpochMilli(routedAt);
    }

    /** 처리한 뒤로 파일이 바뀌지 않았으면 true. */
    public boolean describes(Path file) throws IOException {
        BasicFileAttributes attributes = attributesOf(file);
        return describes(attributes.size(), attributes.lastModifiedTime().toMillis());
    }

    public boolean describes(long fileSize, long fileModifiedAt) {
        return size == fileSize && modifiedAt == fileModifiedAt;
    }

    public RouteRecord completed(String note) {
        return with(RouteState.COMPLETED, source, destination, note);
    }

    /** 사용자가 파일을 직접 옮겼을 때 새 위치를 따라간다. */
    public RouteRecord completedAt(Path movedTo, String note) {
        return with(RouteState.COMPLETED, source, movedTo.toString(), note);
    }

    public RouteRecord originalLeft(String note) {
        return with(RouteState.ORIGINAL_LEFT, source, destination, note);
    }

    /** 남겨 둔 원래 파일의 이름을 사용자가 바꿨을 때 정리된 파일과 함께 새 이름을 따른다. */
    public RouteRecord renamed(Path newSource, Path newDestination) {
        return with(RouteState.KEEPING_ORIGINAL, newSource.toString(), newDestination.toString(), note);
    }

    /** 같은 파일의 이전 기록을 대신한다. */
    public RouteRecord replacing(RouteRecord previous) {
        return new RouteRecord(
                previous.id(), state, source, destination, method,
                size, modifiedAt, routedAt,
                rule, site, leaveReason, batch, note
        );
    }

    public RouteRecord undone(Path restored) throws IOException {
        BasicFileAttributes attributes = attributesOf(restored);
        return new RouteRecord(
                id, RouteState.UNDONE, restored.toString(), destination, method,
                attributes.size(), attributes.lastModifiedTime().toMillis(), routedAt,
                rule, site, leaveReason, batch, null
        );
    }

    /** 원래 위치의 파일이 바뀐 뒤 다시 정리했을 때의 상태로 바꾼다. 남겨 두는 시간도 새로 시작한다. */
    public RouteRecord rerouted(Path original, TransferResult result, Instant now, String note) throws IOException {
        BasicFileAttributes attributes = attributesOf(original);
        return new RouteRecord(
                id, RouteState.KEEPING_ORIGINAL, original.toString(), result.destination().toString(), result.method(),
                attributes.size(), attributes.lastModifiedTime().toMillis(), now.toEpochMilli(),
                rule, site, leaveReason, batch, note
        );
    }

    private RouteRecord with(RouteState newState, String newSource, String newDestination, String newNote) {
        return new RouteRecord(
                id, newState, newSource, newDestination, method,
                size, modifiedAt, routedAt,
                rule, site, leaveReason, batch, newNote
        );
    }

    private static BasicFileAttributes attributesOf(Path file) throws IOException {
        return Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }
}
