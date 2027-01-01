package downloadrouter.history;

public enum RouteState {
    /** 정리했고, 원래 위치에도 아직 남겨 두었다. */
    KEEPING_ORIGINAL,
    /** 정리가 끝났다. */
    COMPLETED,
    /** 정리된 파일이 없어졌거나 내용이 달라서 원래 파일을 지우지 않고 남겼다. */
    ORIGINAL_LEFT,
    /** 규칙이 없는 등의 이유로 건드리지 않았다. */
    LEFT_ALONE,
    /** 사용자가 되돌렸다. */
    UNDONE,
    /** 오류로 정리하지 못했다. */
    FAILED
}
