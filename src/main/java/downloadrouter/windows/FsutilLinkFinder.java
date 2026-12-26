package downloadrouter.windows;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Java에는 하드 링크 목록을 얻는 기능이 없어 Windows의 fsutil을 쓴다. 관리자 권한은 필요 없다. */
public final class FsutilLinkFinder implements LinkFinder {

    @Override
    public List<Path> namesOf(Path file) throws IOException {
        Path absolute = file.toAbsolutePath();
        Command.Result result = Command.run(
                "fsutil hardlink list \"%DOWNLOAD_ROUTER_FILE%\"",
                Map.of("DOWNLOAD_ROUTER_FILE", absolute.toString())
        );
        if (result.exitCode() != 0) {
            throw new IOException("하드 링크 목록을 읽지 못했습니다: " + String.join(" ", result.lines()));
        }

        // 드라이브 문자 없이 "\폴더\파일" 형태로 나온다.
        String drive = absolute.getRoot().toString().replace("\\", "");
        List<Path> names = new ArrayList<>();
        for (String line : result.lines()) {
            try {
                names.add(Path.of(drive + line.strip()));
            } catch (InvalidPathException e) {
                // 읽을 수 없는 경로는 없는 것으로 본다. 그러면 원래 파일을 지우지 않는 쪽으로 처리된다.
            }
        }
        return names;
    }
}
