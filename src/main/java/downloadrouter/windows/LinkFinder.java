package downloadrouter.windows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** 같은 파일을 가리키는 모든 경로를 찾는다. */
@FunctionalInterface
public interface LinkFinder {

    List<Path> namesOf(Path file) throws IOException;
}
