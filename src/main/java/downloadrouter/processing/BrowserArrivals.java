package downloadrouter.processing;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/**
 * 브라우저가 다운로드를 끝낸 순간을 알아챈다.
 * 브라우저는 임시 파일(.crdownload, .part 등)에 받은 뒤 최종 이름으로 바꾸므로,
 * 임시 파일이 사라진 직후 나타난 파일만 브라우저가 받은 파일로 본다.
 * 압축을 풀거나 직접 옮긴 파일은 이 과정을 거치지 않는다.
 */
public final class BrowserArrivals {

    private static final Duration RENAME_WINDOW = Duration.ofSeconds(2);

    private record FinishedTemporary(String name, Instant removedAt) {
    }

    private final Deque<FinishedTemporary> finished = new ArrayDeque<>();

    public void temporaryRemoved(String temporaryName, Instant now) {
        finished.addLast(new FinishedTemporary(temporaryName, now));
    }

    /** 방금 나타난 파일이 브라우저가 이름을 바꿔 완성한 파일이면 true. 임시 파일 하나는 한 번만 짝지어진다. */
    public boolean claim(String fileName, Instant now) {
        finished.removeIf(temporary -> temporary.removedAt().plus(RENAME_WINDOW).isBefore(now));

        // 이름을 바꾸면 "사라짐"과 "나타남"이 연달아 오므로 가장 최근 것부터 맞춰 본다.
        for (Iterator<FinishedTemporary> iterator = finished.descendingIterator(); iterator.hasNext(); ) {
            if (mayBecome(iterator.next().name(), fileName)) {
                iterator.remove();
                return true;
            }
        }
        return false;
    }

    private static boolean mayBecome(String temporaryName, String fileName) {
        String base = temporaryName.substring(0, temporaryName.lastIndexOf('.'));
        if (base.equalsIgnoreCase(fileName)) {
            return true;
        }

        // 이름이 정해지기 전에는 "확인되지 않음 12345.crdownload"처럼 언어마다 다른 이름에 번호가 붙는다.
        if (base.matches(".*\\d+")) {
            return true;
        }

        // Firefox는 "보고서.Ab3xYz.pdf.part"처럼 이름 중간에 임의의 글자를 넣는다.
        return temporaryName.toLowerCase().endsWith(".part")
                && FileNames.extensionOf(base).equals(FileNames.extensionOf(fileName));
    }
}
