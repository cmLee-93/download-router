package downloadrouter.engine;

import downloadrouter.history.RouteRecord;

/** 엔진에서 일어난 일을 화면에 알린다. 엔진 스레드에서 불리므로 화면을 바꾸려면 화면 스레드로 넘겨야 한다. */
public interface EngineListener {

    default void statusChanged(EngineStatus status) {
    }

    default void historyChanged() {
    }

    default void routed(RouteRecord record) {
    }

    default void failed(RouteRecord record) {
    }
}
