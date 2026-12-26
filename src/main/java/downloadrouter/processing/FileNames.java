package downloadrouter.processing;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 파일 이름만 보고 판단할 수 있는 것들을 모아 둔다. */
public final class FileNames {

    public static final List<String> ARCHIVES =
            List.of("zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "xz", "zst", "alz", "egg", "iso");
    public static final List<String> PROGRAMS =
            List.of("exe", "msi", "msix", "msixbundle", "appx", "appxbundle");

    /** 복사 중인 파일에 붙이는 이름. 중간에 꺼져도 이 이름만 찾아 지우면 된다. */
    public static final String ROUTER_TEMPORARY_PREFIX = "~download-router-";

    private static final List<String> BROWSER_TEMPORARY =
            List.of("crdownload", "part", "partial", "opdownload", "crswap");
    private static final List<String> OTHER_TEMPORARY =
            List.of("tmp", "temp", "download", "filepart", "aria2", "!ut", "!qb", "bc!");

    // "이름 (2).zip", "이름 (2).tar.gz"처럼 브라우저가 붙인 번호를 찾는다.
    private static final Pattern NUMBERED = Pattern.compile("^(.+) \\(\\d{1,3}\\)((?:\\.tar)?\\.[^.]+)?$");
    private static final Pattern EXTENSION = Pattern.compile("(?i)((?:\\.tar)?\\.[^.\\s]+)$");

    private FileNames() {
    }

    public static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static boolean isArchive(String fileName) {
        return ARCHIVES.contains(extensionOf(fileName));
    }

    public static boolean isProgram(String fileName) {
        return PROGRAMS.contains(extensionOf(fileName));
    }

    public static boolean isBrowserTemporary(String fileName) {
        return BROWSER_TEMPORARY.contains(extensionOf(fileName));
    }

    /** 다운로드 중이거나 편집기가 잠깐 만드는 파일이면 true. 이런 파일은 어떤 규칙으로도 옮기지 않는다. */
    public static boolean isTemporary(String fileName) {
        return isBrowserTemporary(fileName)
                || OTHER_TEMPORARY.contains(extensionOf(fileName))
                || fileName.startsWith("~$")
                || fileName.startsWith("~WR")
                || fileName.startsWith(".~lock.")
                || fileName.startsWith(ROUTER_TEMPORARY_PREFIX);
    }

    /** "보고서.pdf"와 2를 받아 "보고서 (2).pdf"를 만든다. */
    public static String numbered(String fileName, int number) {
        Matcher extension = EXTENSION.matcher(fileName);
        if (!extension.find() || extension.start() == 0) {
            return fileName + " (" + number + ")";
        }
        return fileName.substring(0, extension.start()) + " (" + number + ")" + extension.group(1);
    }

    /** 브라우저가 붙인 " (1)" 같은 번호를 뗀다. 번호가 없으면 그대로 돌려준다. */
    public static String withoutNumber(String fileName) {
        Matcher numbered = NUMBERED.matcher(fileName);
        if (!numbered.matches()) {
            return fileName;
        }
        return numbered.group(1) + (numbered.group(2) == null ? "" : numbered.group(2));
    }
}
