package downloadrouter.engine;

import java.nio.file.Path;

public record EngineStatus(State state, Path directory) {

    public enum State {
        WATCHING,
        PAUSED,
        /** 지켜볼 폴더가 없다. 드라이브가 늦게 연결될 수 있어 계속 다시 확인한다. */
        FOLDER_MISSING
    }
}
