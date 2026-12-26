package downloadrouter.windows;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 현재 사용자 레지스트리(HKCU)를 읽고 쓴다. */
final class WindowsRegistry {

    private static final Pattern VALUE_LINE = Pattern.compile("^\\s+(.+?)\\s{4}REG_[A-Z_]+\\s{4}(.*)$");

    private WindowsRegistry() {
    }

    static Optional<String> read(String key, String name) throws IOException {
        Command.Result result = Command.run(
                "reg query \"%DR_KEY%\" /v \"%DR_NAME%\"",
                Map.of("DR_KEY", key, "DR_NAME", name)
        );
        for (String line : result.lines()) {
            Matcher value = VALUE_LINE.matcher(line);
            if (value.matches() && value.group(1).equalsIgnoreCase(name)) {
                return Optional.of(value.group(2));
            }
        }
        return Optional.empty();
    }

    static void write(String key, String name, String value) throws IOException {
        // reg.exe는 값 안의 따옴표 앞에 역슬래시를 붙여야 그대로 저장한다.
        run(List.of("reg.exe", "add", key, "/v", name, "/t", "REG_SZ", "/d", value.replace("\"", "\\\""), "/f"));
    }

    static void delete(String key, String name) throws IOException {
        if (read(key, name).isPresent()) {
            run(List.of("reg.exe", "delete", key, "/v", name, "/f"));
        }
    }

    private static void run(List<String> command) throws IOException {
        if (Command.run(new ProcessBuilder(command)).exitCode() != 0) {
            throw new IOException("레지스트리를 바꾸지 못했습니다: " + command.get(2));
        }
    }
}
