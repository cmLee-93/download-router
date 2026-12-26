package downloadrouter.ui;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** 화면에 보여 줄 시각, 크기, 위치를 짧게 적는다. */
final class Texts {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일");
    private static final String[] UNITS = {"KB", "MB", "GB", "TB"};

    private Texts() {
    }

    static String time(Instant instant, ZonedDateTime now) {
        Duration elapsed = Duration.between(instant, now);
        if (elapsed.toMinutes() < 1) {
            return "방금";
        }
        if (elapsed.toHours() < 1) {
            return elapsed.toMinutes() + "분 전";
        }

        ZonedDateTime time = instant.atZone(now.getZone());
        LocalDate today = now.toLocalDate();
        if (time.toLocalDate().equals(today)) {
            return "오늘 " + TIME.format(time);
        }
        if (time.toLocalDate().equals(today.minusDays(1))) {
            return "어제 " + TIME.format(time);
        }
        return (time.getYear() == now.getYear() ? DAY : DATE).format(time);
    }

    static String size(long bytes) {
        double value = Math.ceil(bytes / 1024.0);
        int unit = 0;
        while (value >= 1000 && unit < UNITS.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(value < 10 && unit > 0 ? "%.1f %s" : "%,.0f %s", value, UNITS[unit]);
    }

    static String count(long number) {
        return String.format("%,d개", number);
    }

    /** 다운로드 폴더 아래라면 하위 폴더 이름만, 다른 곳이면 전체 경로를 적는다. */
    static String folder(Path folder, Path watchDirectory) {
        if (folder.equals(watchDirectory)) {
            return "다운로드 폴더";
        }
        return folder.startsWith(watchDirectory) ? watchDirectory.relativize(folder).toString() : folder.toString();
    }
}
