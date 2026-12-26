package downloadrouter.engine;

import downloadrouter.config.RoutingRule;

import java.nio.file.Path;
import java.util.List;

/**
 * 이미 있던 파일을 어떻게 정리할지에 대한 계획.
 *
 * @param groups    규칙별로 묶은 파일
 * @param untouched 맞는 규칙이 없어 그대로 둘 파일 수
 */
public record CleanupPlan(List<Group> groups, int untouched) {

    /**
     * @param downloaded 브라우저로 받은 기록이 있으면 true. 기록이 없으면 압축을 풀어 놓은 프로그램의 일부일 수 있다.
     */
    public record Group(RoutingRule rule, boolean downloaded, List<Path> files, long totalBytes) {
    }
}
