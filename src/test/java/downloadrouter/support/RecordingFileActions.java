package downloadrouter.support;

import downloadrouter.windows.FileActions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** 파일을 실제로 여는 대신 기록하고, 휴지통 대신 지정한 폴더로 옮긴다. */
public final class RecordingFileActions implements FileActions {

    private final Path trash;
    private final List<Path> opened = new CopyOnWriteArrayList<>();

    public RecordingFileActions(Path trash) {
        this.trash = trash;
    }

    @Override
    public void open(Path file) {
        opened.add(file);
    }

    @Override
    public void reveal(Path file) {
    }

    @Override
    public boolean moveToTrash(Path file) {
        try {
            Files.createDirectories(trash);
            Files.move(file, trash.resolve(UUID.randomUUID() + "-" + file.getFileName()));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public List<Path> opened() {
        return List.copyOf(opened);
    }

    public List<String> trashedContents() {
        if (Files.notExists(trash)) {
            return List.of();
        }
        try (var files = Files.list(trash)) {
            return files.map(file -> {
                try {
                    return Files.readString(file);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
