package downloadrouter.config;

import downloadrouter.processing.DownloadOrigin;
import downloadrouter.windows.DownloadsFolder;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 프로그램 설정.
 *
 * @param watchDirectory       지켜볼 폴더. 비어 있으면 Windows에 지정된 다운로드 폴더를 쓴다.
 * @param keepOriginalMinutes  정리한 뒤 원래 위치에도 남겨 두는 시간. 이 동안은 브라우저 다운로드 목록에서 그대로 열 수 있다.
 * @param browserDownloadsOnly 브라우저가 받은 파일만 정리한다. 압축을 풀었거나 직접 옮겨 둔 파일은 건드리지 않는다.
 * @param startWithWindows     Windows에 로그인할 때 자동으로 시작한다.
 * @param notifyWhenRouted     정리할 때마다 알림을 띄운다.
 * @param rules                위에서부터 확인할 규칙 목록.
 */
public record Settings(
        String watchDirectory,
        int keepOriginalMinutes,
        boolean browserDownloadsOnly,
        boolean startWithWindows,
        boolean notifyWhenRouted,
        List<RoutingRule> rules
) {

    private static final int THREE_DAYS = 3 * 24 * 60;

    public Settings {
        watchDirectory = watchDirectory == null ? "" : watchDirectory.strip();
        keepOriginalMinutes = Math.max(0, keepOriginalMinutes);
        rules = rules == null ? DefaultRules.create() : rules.stream().filter(Objects::nonNull).toList();
    }

    public static Settings defaults() {
        return new Settings("", THREE_DAYS, true, true, false, DefaultRules.create());
    }

    public Path watchPath() {
        return watchDirectory.isEmpty() ? DownloadsFolder.locate() : Path.of(watchDirectory);
    }

    public Duration keepOriginalFor() {
        return Duration.ofMinutes(keepOriginalMinutes);
    }

    public Optional<RoutingRule> findRule(String fileName, DownloadOrigin origin) {
        return rules.stream().filter(rule -> rule.matches(fileName, origin)).findFirst();
    }

    public Settings withWatchDirectory(String value) {
        return new Settings(value, keepOriginalMinutes, browserDownloadsOnly, startWithWindows, notifyWhenRouted, rules);
    }

    public Settings withKeepOriginalMinutes(int value) {
        return new Settings(watchDirectory, value, browserDownloadsOnly, startWithWindows, notifyWhenRouted, rules);
    }

    public Settings withBrowserDownloadsOnly(boolean value) {
        return new Settings(watchDirectory, keepOriginalMinutes, value, startWithWindows, notifyWhenRouted, rules);
    }

    public Settings withStartWithWindows(boolean value) {
        return new Settings(watchDirectory, keepOriginalMinutes, browserDownloadsOnly, value, notifyWhenRouted, rules);
    }

    public Settings withNotifyWhenRouted(boolean value) {
        return new Settings(watchDirectory, keepOriginalMinutes, browserDownloadsOnly, startWithWindows, value, rules);
    }

    public Settings withRules(List<RoutingRule> value) {
        return new Settings(watchDirectory, keepOriginalMinutes, browserDownloadsOnly, startWithWindows, notifyWhenRouted, value);
    }
}
