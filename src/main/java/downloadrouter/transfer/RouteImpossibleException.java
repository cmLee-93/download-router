package downloadrouter.transfer;

import downloadrouter.processing.LeaveReason;

import java.io.IOException;

/** 다시 시도해도 달라지지 않는 이유로 정리할 수 없을 때 던진다. */
public class RouteImpossibleException extends IOException {

    private final transient LeaveReason reason;

    public RouteImpossibleException(LeaveReason reason) {
        super(reason.description());
        this.reason = reason;
    }

    public LeaveReason reason() {
        return reason;
    }
}
