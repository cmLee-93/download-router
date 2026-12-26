package downloadrouter.support;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.UserDefinedFileAttributeView;

/** 실제 프로그램들이 파일을 만드는 방식을 흉내 낸다. */
public final class TestFiles {

    private TestFiles() {
    }

    /** 브라우저처럼 임시 이름으로 받은 뒤 이름을 바꾸고, 그다음 출처를 표시한다. */
    public static Path downloadWithBrowser(Path directory, String fileName, String content, String url) throws IOException {
        Path temporary = Files.writeString(directory.resolve(fileName + ".crdownload"), content);
        Path file = Files.move(temporary, directory.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
        markAsDownloaded(file, url);
        return file;
    }

    public static void markAsDownloaded(Path file, String url) throws IOException {
        String zone = "[ZoneTransfer]\r\nZoneId=3\r\nReferrerUrl=https://page.example.com/list\r\nHostUrl=" + url + "\r\n";
        Files.getFileAttributeView(file, UserDefinedFileAttributeView.class)
                .write("Zone.Identifier", ByteBuffer.wrap(zone.getBytes(StandardCharsets.UTF_8)));
    }

    /** 오피스 프로그램처럼 새 파일에 저장한 뒤 원래 이름과 바꿔치기한다. */
    public static void saveLikeOffice(Path file, String content) throws IOException {
        Path temporary = Files.writeString(file.resolveSibling("~WRD0001.tmp"), content);
        Files.delete(file);
        Files.move(temporary, file);
    }
}
