package downloadrouter.windows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Windows에 들어 있는 명령을 실행하고 출력을 읽는다. */
final class Command {

    private static final int TIMEOUT_SECONDS = 15;

    record Result(int exitCode, List<String> lines) {
    }

    private Command() {
    }

    /**
     * 출력을 UTF-8로 받는다. 기본 문자셋(MS949)으로 받으면 일부 기호나 외국어가 물음표로 바뀐다.
     * 파일 이름처럼 특수 문자가 섞일 수 있는 값은 명령에 직접 넣지 않고 환경 변수로 넘긴다.
     */
    static Result run(String commandLine, Map<String, String> variables) throws IOException {
        ProcessBuilder builder = new ProcessBuilder("cmd.exe", "/d", "/c", "chcp 65001>nul & " + commandLine);
        builder.environment().putAll(variables);
        return run(builder);
    }

    static Result run(ProcessBuilder builder) throws IOException {
        Process process = builder.redirectErrorStream(true).start();
        process.getOutputStream().close();
        try {
            String output = CompletableFuture.supplyAsync(() -> readOutput(process)).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return new Result(process.waitFor(), output.lines().filter(line -> !line.isBlank()).toList());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("명령 실행이 중단되었습니다: " + builder.command(), e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IOException("명령을 끝내지 못했습니다: " + builder.command(), e);
        } finally {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    private static String readOutput(Process process) {
        try {
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
