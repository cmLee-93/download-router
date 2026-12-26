package downloadrouter.ui;

import downloadrouter.config.AppPaths;
import downloadrouter.config.Settings;
import downloadrouter.config.SettingsStore;
import downloadrouter.engine.RouterEngine;
import downloadrouter.windows.FileActions;

import java.io.IOException;
import java.util.function.UnaryOperator;

/** 여러 화면이 함께 쓰는 것들. 설정을 바꾸면 저장하고 바로 적용한다. */
public record AppContext(RouterEngine engine, SettingsStore settingsStore, FileActions fileActions, AppPaths paths) {

    public Settings settings() {
        return engine.settings();
    }

    public void changeSettings(UnaryOperator<Settings> change) {
        Settings next = change.apply(settings());
        try {
            settingsStore.save(next);
        } catch (IOException e) {
            Dialogs.error(null, "설정을 저장하지 못했습니다.", e);
            return;
        }
        engine.applySettings(next);
    }
}
