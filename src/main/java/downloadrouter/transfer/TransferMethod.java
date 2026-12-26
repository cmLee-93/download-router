package downloadrouter.transfer;

public enum TransferMethod {
    /** 같은 드라이브라서 하드 링크로 연결했다. 두 경로가 같은 파일이다. */
    HARD_LINK,
    /** 다른 드라이브라서 복사하고 내용이 같은지 확인했다. */
    COPY,
    /** 내용이 같은 파일이 이미 있어서 새로 만들지 않았다. */
    ALREADY_THERE
}
