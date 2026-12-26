package downloadrouter.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/** 설정을 사람이 읽을 수 있는 JSON 파일로 저장한다. */
public final class SettingsStore {

    /**
     * @param problem 설정 파일을 읽지 못했을 때 사용자에게 알릴 내용. 문제가 없으면 null
     */
    public record Loaded(Settings settings, String problem) {
    }

    private static final Logger LOG = Logger.getLogger(SettingsStore.class.getName());

    private final Path file;
    private final Path backup;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public SettingsStore(Path file) {
        this.file = file;
        this.backup = file.resolveSibling(file.getFileName() + ".bak");
    }

    public Loaded load() throws IOException {
        if (Files.notExists(file)) {
            Settings defaults = Settings.defaults();
            save(defaults);
            return new Loaded(defaults, null);
        }

        try {
            return new Loaded(read(file), null);
        } catch (JsonParseException | IllegalStateException e) {
            LOG.log(Level.WARNING, "설정 파일을 읽지 못했습니다.", e);
            Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            Loaded recovered = recover();
            write(recovered.settings());
            return recovered;
        }
    }

    public void save(Settings settings) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (Files.exists(file)) {
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
        }
        write(settings);
    }

    /** 다 쓴 다음에 한 번에 바꿔서, 도중에 꺼져도 반만 쓴 설정이 남지 않는다. */
    private void write(Settings settings) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".new");
        Files.writeString(temporary, gson.toJson(settings));
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** 파일을 직접 고치다 보면 경로에 쓸 수 없는 글자가 들어갈 수 있다. */
    private static void requireValidPaths(Settings settings) {
        try {
            Path.of(settings.watchDirectory());
            settings.rules().forEach(rule -> Path.of(rule.destination()));
        } catch (InvalidPathException e) {
            throw new IllegalStateException("경로가 올바르지 않습니다: " + e.getInput(), e);
        }
    }

    private Loaded recover() throws IOException {
        try {
            Settings previous = read(backup);
            return new Loaded(previous, "설정 파일에 잘못된 부분이 있어 바로 전 설정을 불러왔습니다.");
        } catch (IOException | JsonParseException | IllegalStateException e) {
            return new Loaded(Settings.defaults(), "설정 파일을 읽을 수 없어 기본 설정으로 시작했습니다.");
        }
    }

    /** 파일에 없는 항목은 기본값으로 채운다. 새 버전에서 설정이 늘어나도 예전 파일을 그대로 쓸 수 있다. */
    private Settings read(Path source) throws IOException {
        JsonObject merged = gson.toJsonTree(Settings.defaults()).getAsJsonObject();
        JsonObject saved = JsonParser.parseString(Files.readString(source)).getAsJsonObject();
        saved.entrySet().forEach(entry -> merged.add(entry.getKey(), entry.getValue()));

        Settings settings = gson.fromJson(merged, Settings.class);
        requireValidPaths(settings);
        return settings;
    }
}
