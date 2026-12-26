package downloadrouter.config;

import downloadrouter.processing.DownloadOrigin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("SettingsStore 테스트")
class SettingsStoreTest {

    @TempDir
    Path tempDirectory;

    @Test
    @DisplayName("설정 파일이 없으면 기본 설정으로 시작하고 파일을 만든다")
    void shouldCreateDefaults() throws Exception {
        Path file = tempDirectory.resolve("새 폴더").resolve("settings.json");

        SettingsStore.Loaded loaded = new SettingsStore(file).load();

        assertNull(loaded.problem());
        assertTrue(loaded.settings().startWithWindows());
        assertTrue(Files.exists(file));
        assertEquals("토렌트", loaded.settings().findRule("a.torrent", DownloadOrigin.NONE).orElseThrow().destination());
    }

    @Test
    @DisplayName("저장한 설정을 그대로 다시 읽는다")
    void shouldRoundTrip() throws Exception {
        SettingsStore store = new SettingsStore(tempDirectory.resolve("settings.json"));
        Settings settings = Settings.defaults().withKeepOriginalMinutes(90).withWatchDirectory("D:\\받은 파일");

        store.save(settings);

        assertEquals(new SettingsStore.Loaded(settings, null), store.load());
    }

    @Test
    @DisplayName("파일에 없는 항목은 기본값으로 채운다")
    void shouldFillMissingValues() throws Exception {
        Path file = Files.writeString(tempDirectory.resolve("settings.json"), "{\"keepOriginalMinutes\": 30}");

        Settings settings = new SettingsStore(file).load().settings();

        assertEquals(30, settings.keepOriginalMinutes());
        assertTrue(settings.browserDownloadsOnly());
        assertFalse(settings.rules().isEmpty());
    }

    @Test
    @DisplayName("설정 파일이 망가지면 바로 전 설정을 불러오고 알려 준다")
    void shouldRecoverPreviousSettings() throws Exception {
        Path file = tempDirectory.resolve("settings.json");
        SettingsStore store = new SettingsStore(file);
        store.save(Settings.defaults().withKeepOriginalMinutes(10));
        store.save(Settings.defaults().withKeepOriginalMinutes(20));

        Files.writeString(file, "{ 잘못된 내용");
        SettingsStore.Loaded loaded = store.load();

        assertEquals(10, loaded.settings().keepOriginalMinutes());
        assertNotNull(loaded.problem());
        assertTrue(Files.exists(tempDirectory.resolve("settings.json.broken")));
        assertNull(store.load().problem(), "한 번 알린 뒤에는 고쳐진 설정으로 시작해야 한다.");
    }

    @Test
    @DisplayName("직접 고치다 경로에 쓸 수 없는 글자를 넣어도 프로그램은 시작된다")
    void shouldSurviveInvalidPath() throws Exception {
        Path file = Files.writeString(tempDirectory.resolve("settings.json"), "{\"watchDirectory\": \"C:\\\\a?b\"}");

        SettingsStore.Loaded loaded = new SettingsStore(file).load();

        assertEquals("", loaded.settings().watchDirectory());
        assertNotNull(loaded.problem());
        assertNull(new SettingsStore(tempDirectory.resolve("다른 파일.json")).load().problem());
    }
}
