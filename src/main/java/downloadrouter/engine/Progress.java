package downloadrouter.engine;

/** 오래 걸리는 작업의 진행 상황을 받고, 필요하면 멈추게 한다. */
public interface Progress {

    void advanced(int done, int total);

    boolean isCancelled();
}
