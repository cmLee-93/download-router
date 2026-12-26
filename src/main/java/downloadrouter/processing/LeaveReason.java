package downloadrouter.processing;

/** 받은 파일을 정리하지 않고 그대로 둔 이유. */
public enum LeaveReason {
    NO_RULE("맞는 규칙이 없음"),
    NOT_FROM_BROWSER("브라우저가 직접 받은 파일이 아님"),
    PAUSED("멈춰 둔 동안 받음"),
    COMPANION_FOLDER("함께 저장된 폴더가 있는 웹 페이지"),
    SAME_FOLDER("보낼 폴더가 다운로드 폴더와 같음"),
    PATH_TOO_LONG("옮기면 경로가 너무 길어 열리지 않을 수 있음");

    private final String description;

    LeaveReason(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
