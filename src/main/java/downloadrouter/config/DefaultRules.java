package downloadrouter.config;

import downloadrouter.processing.FileNames;

import java.util.List;

/** 처음 실행할 때 채워 두는 규칙. 위에 있는 규칙부터 확인한다. */
final class DefaultRules {

    private DefaultRules() {
    }

    static List<RoutingRule> create() {
        return List.of(
                RoutingRule.forExtensions("토렌트", List.of("torrent"), "토렌트").withOpenAfterRouting(true),
                RoutingRule.forExtensions("PDF", List.of("pdf"), "pdf"),
                RoutingRule.forExtensions("압축 파일", FileNames.ARCHIVES, "압축파일"),
                RoutingRule.forExtensions("실행 파일", FileNames.PROGRAMS, "실행파일"),
                RoutingRule.forExtensions(
                        "문서",
                        List.of("doc", "docx", "hwp", "hwpx", "xls", "xlsx", "csv", "ppt", "pptx", "txt", "rtf", "md", "html", "htm", "mhtml"),
                        "문서"
                ),
                RoutingRule.forExtensions("자막", List.of("ass", "ssa", "smi", "srt", "vtt", "sub", "sup"), "자막"),
                RoutingRule.forExtensions("동영상", List.of("mp4", "mkv", "avi", "mov", "wmv", "webm", "m4v"), "동영상"),
                RoutingRule.forExtensions("음악", List.of("mp3", "m4a", "flac", "wav", "ogg", "aac", "opus"), "음악"),
                RoutingRule.forExtensions("이미지", List.of("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "avif", "svg"), "이미지")
        );
    }
}
