package downloadrouter.config;

import downloadrouter.processing.DownloadOrigin;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * 정리 규칙 하나.
 * 확장자, 받은 사이트, 파일 이름 중 적어 둔 조건이 모두 맞아야 한다. 조건 하나에 값이 여러 개면 그중 하나만 맞으면 된다.
 */
public record RoutingRule(
        String name,
        boolean enabled,
        List<String> extensions,
        List<String> sites,
        List<String> namePatterns,
        String destination,
        boolean openAfterRouting
) {

    public RoutingRule {
        name = name == null ? "" : name.strip();
        extensions = normalize(extensions, value -> value.strip().toLowerCase(Locale.ROOT).replaceFirst("^\\*?\\.", ""));
        sites = normalize(sites, DownloadOrigin::siteOf);
        namePatterns = normalize(namePatterns, String::strip);
        destination = destination == null ? "" : destination.strip();
    }

    public static RoutingRule forExtensions(String name, List<String> extensions, String destination) {
        return new RoutingRule(name, true, extensions, List.of(), List.of(), destination, false);
    }

    public RoutingRule withEnabled(boolean newEnabled) {
        return new RoutingRule(name, newEnabled, extensions, sites, namePatterns, destination, openAfterRouting);
    }

    public RoutingRule withOpenAfterRouting(boolean newOpenAfterRouting) {
        return new RoutingRule(name, enabled, extensions, sites, namePatterns, destination, newOpenAfterRouting);
    }

    public boolean hasCondition() {
        return !(extensions.isEmpty() && sites.isEmpty() && namePatterns.isEmpty());
    }

    public boolean matches(String fileName, DownloadOrigin origin) {
        return enabled && hasCondition() && matchesExtension(fileName) && matchesSite(origin) && matchesName(fileName);
    }

    /** 보낼 폴더를 짧게 적었으면 다운로드 폴더의 하위 폴더로, 전체 경로를 적었으면 그 위치로 본다. */
    public Path destinationIn(Path watchDirectory) {
        return watchDirectory.resolve(destination).normalize();
    }

    private boolean matchesExtension(String fileName) {
        String lowerCaseName = fileName.toLowerCase(Locale.ROOT);
        return extensions.isEmpty() || extensions.stream().anyMatch(extension -> lowerCaseName.endsWith("." + extension));
    }

    private boolean matchesSite(DownloadOrigin origin) {
        return sites.isEmpty() || sites.stream().anyMatch(origin::isFrom);
    }

    private boolean matchesName(String fileName) {
        return namePatterns.isEmpty() || namePatterns.stream().anyMatch(pattern -> matchesPattern(fileName, pattern));
    }

    /** *나 ?가 있으면 이름 전체와 비교하고, 없으면 그 말이 들어 있는지만 본다. */
    private static boolean matchesPattern(String fileName, String pattern) {
        String composedName = compose(fileName);
        String composedPattern = compose(pattern);
        if (!pattern.contains("*") && !pattern.contains("?")) {
            return composedName.contains(composedPattern);
        }

        String regex = Pattern.quote(composedPattern).replace("*", "\\E.*\\Q").replace("?", "\\E.\\Q");
        return composedName.matches(regex);
    }

    /** macOS에서 만든 파일은 한글 자모가 풀려 있을 수 있어 같은 형태로 맞춘다. */
    private static String compose(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    private static List<String> normalize(List<String> values, UnaryOperator<String> normalizer) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(Objects::nonNull).map(normalizer).filter(value -> !value.isBlank()).distinct().toList();
    }
}
