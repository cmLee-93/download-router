package downloadrouter.engine;

/**
 * @param done       옮기거나 되돌린 파일의 수
 * @param duplicates 똑같은 파일이 이미 있어 휴지통으로 보낸 파일의 수
 * @param failed     처리하지 못해 그대로 둔 파일의 수
 */
public record CleanupResult(int done, int duplicates, int failed) {
}
