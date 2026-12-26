package downloadrouter.processing;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.UserDefinedFileAttributeView;
import java.util.Locale;

/**
 * 파일을 어디서 받았는지에 대한 정보.
 * 브라우저는 받은 파일의 Zone.Identifier 스트림에 출처를 남기는데, 여기서 사이트 이름만 꺼내 쓴다.
 * 주소 전체에는 로그인 토큰이 섞일 수 있어 보관하지 않는다.
 */
public record DownloadOrigin(boolean recorded, String referrerSite, String sourceSite, String urlFileName) {

    public static final DownloadOrigin NONE = new DownloadOrigin(false, "", "", "");

    private static final String ZONE_STREAM = "Zone.Identifier";
    private static final int MAX_ZONE_SIZE = 64 * 1024;

    public static DownloadOrigin read(Path file) {
        try {
            UserDefinedFileAttributeView streams = Files.getFileAttributeView(file, UserDefinedFileAttributeView.class);
            if (streams == null) {
                return NONE;
            }

            ByteBuffer buffer = ByteBuffer.allocate(Math.min(streams.size(ZONE_STREAM), MAX_ZONE_SIZE));
            streams.read(ZONE_STREAM, buffer);
            return parse(new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            // 표시가 없는 파일이거나, 스트림을 지원하지 않는 드라이브다.
            return NONE;
        }
    }

    static DownloadOrigin parse(String zone) {
        String referrer = "";
        String host = null;

        for (String line : zone.split("\\R")) {
            if (line.startsWith("ReferrerUrl=")) {
                referrer = line.substring("ReferrerUrl=".length());
            } else if (line.startsWith("HostUrl=")) {
                host = line.substring("HostUrl=".length());
            }
        }

        // 압축 프로그램이나 탐색기가 붙인 표시에는 보통 HostUrl이 없다.
        if (host == null) {
            return NONE;
        }
        return new DownloadOrigin(true, siteOf(referrer), siteOf(host), fileNameOf(host));
    }

    /** "https://www.example.com/a?b"와 "example.com"을 모두 "example.com"으로 바꾼다. 사이트가 아니면 빈 문자열이다. */
    public static String siteOf(String address) {
        String site = address.strip().toLowerCase(Locale.ROOT);
        if (site.startsWith("blob:")) {
            site = site.substring("blob:".length());
        }

        int scheme = site.indexOf("://");
        if (scheme >= 0) {
            site = site.startsWith("file:") ? "" : site.substring(scheme + 3);
        } else if (site.startsWith("about:") || site.startsWith("data:")) {
            return "";
        }

        site = site.split("[/?#\\\\]", 2)[0];
        site = site.substring(site.lastIndexOf('@') + 1).replaceFirst(":\\d+$", "");
        return site.startsWith("www.") ? site.substring("www.".length()) : site;
    }

    /** 사이트 자체이거나 그 하위 주소에서 받은 파일이면 true. */
    public boolean isFrom(String site) {
        return belongsTo(referrerSite, site) || belongsTo(sourceSite, site);
    }

    /** 화면에 보여 줄 사이트. 파일 서버보다 사용자가 보고 있던 페이지를 우선한다. */
    public String site() {
        return referrerSite.isEmpty() ? sourceSite : referrerSite;
    }

    /**
     * 압축을 풀어 나온 파일로 보이면 true.
     * 일부 압축 프로그램은 풀린 실행 파일에 압축 파일의 출처를 그대로 복사하므로, 주소의 파일 종류와 비교해 가려낸다.
     */
    public boolean looksExtracted(String fileName) {
        if (FileNames.isArchive(fileName)) {
            return false;
        }
        if (FileNames.isProgram(fileName)) {
            return !FileNames.extensionOf(urlFileName).equals(FileNames.extensionOf(fileName));
        }
        return FileNames.isArchive(urlFileName);
    }

    private static boolean belongsTo(String host, String site) {
        return !site.isEmpty() && (host.equals(site) || host.endsWith("." + site));
    }

    private static String fileNameOf(String url) {
        String path = url.strip().split("[?#]", 2)[0];
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
