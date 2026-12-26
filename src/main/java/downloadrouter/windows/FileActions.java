package downloadrouter.windows;

import java.io.IOException;
import java.nio.file.Path;

/** 사용자 대신 파일을 열거나 휴지통으로 보내는 일. */
public interface FileActions {

    /** 기본 프로그램으로 연다. */
    void open(Path file) throws IOException;

    /** 탐색기에서 파일이 있는 폴더를 열고 그 파일을 선택한다. */
    void reveal(Path file) throws IOException;

    /** 휴지통으로 보낸다. 보내지 못했으면 false이고 파일은 그대로 남는다. */
    boolean moveToTrash(Path file);
}
