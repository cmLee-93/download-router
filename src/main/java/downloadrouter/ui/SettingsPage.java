package downloadrouter.ui;

import downloadrouter.windows.AutoStart;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.nio.file.Path;
import java.util.function.Consumer;

/** 다운로드 폴더, 원래 파일을 남겨 두는 시간, 자동 실행을 정하는 화면. */
final class SettingsPage extends JPanel {

    private record KeepChoice(int minutes, String text) {

        private static final KeepChoice[] ALL = {
                new KeepChoice(0, "남기지 않음"),
                new KeepChoice(60, "1시간"),
                new KeepChoice(6 * 60, "6시간"),
                new KeepChoice(24 * 60, "하루"),
                new KeepChoice(3 * 24 * 60, "3일"),
                new KeepChoice(7 * 24 * 60, "일주일")
        };

        @Override
        public String toString() {
            return text;
        }
    }

    private final AppContext context;
    private final JPanel cards = Parts.column();

    SettingsPage(AppContext context) {
        super(new BorderLayout(0, 14));
        this.context = context;
        Parts.padded(this, 20, 24, 12, 24);
        add(Parts.title("설정"), BorderLayout.NORTH);
        add(new ScrollColumn(cards), BorderLayout.CENTER);
        refresh();
    }

    void refresh() {
        cards.removeAll();
        addCard(watchDirectoryCard());
        addCard(keepOriginalCard());
        addCard(autoStartCard());
        addCard(browserOnlyCard());
        addCard(notifyCard());
        addCard(Parts.card(
                "쌓여 있던 파일 정리",
                Parts.button("살펴보기…", () -> CleanupDialog.open(this, context)),
                "이 프로그램을 쓰기 전부터 있던 파일을 미리 보고 폴더로 옮깁니다."
        ));
        addCard(Parts.card(
                "Download Router " + version(),
                Parts.button("기록 폴더 열기", this::openDataDirectory),
                "설정과 정리 기록은 이 컴퓨터에만 저장합니다."
        ));
        cards.revalidate();
        cards.repaint();
    }

    private void addCard(JPanel card) {
        cards.add(card);
        cards.add(Parts.gap(8));
    }

    private JPanel watchDirectoryCard() {
        Path current = context.settings().watchPath();
        boolean followsWindows = context.settings().watchDirectory().isEmpty();
        JPanel buttons = Parts.row();
        if (!followsWindows) {
            buttons.add(Parts.button("Windows 설정 따르기", () -> watch("")));
            buttons.add(Parts.gap(8));
        }
        buttons.add(Parts.button("바꾸기…", () ->
                FolderField.choose(this, current).ifPresent(chosen -> watch(chosen.toString()))));

        return Parts.card(
                "다운로드 폴더",
                buttons,
                current + (followsWindows ? "  (Windows에 지정된 다운로드 폴더)" : ""),
                "다른 폴더에 저장한 파일은 건드리지 않습니다."
        );
    }

    private void watch(String directory) {
        context.changeSettings(settings -> settings.withWatchDirectory(directory));
        refresh();
    }

    private JPanel keepOriginalCard() {
        JComboBox<KeepChoice> choices = new JComboBox<>(KeepChoice.ALL);
        int minutes = context.settings().keepOriginalMinutes();
        KeepChoice current = null;
        for (KeepChoice choice : KeepChoice.ALL) {
            if (choice.minutes() == minutes) {
                current = choice;
            }
        }
        if (current == null) {
            current = new KeepChoice(minutes, minutes + "분");
            choices.addItem(current);
        }
        choices.setSelectedItem(current);
        choices.addActionListener(event -> {
            int chosen = ((KeepChoice) choices.getSelectedItem()).minutes();
            context.changeSettings(settings -> settings.withKeepOriginalMinutes(chosen));
        });

        return Parts.card(
                "원래 위치에 남겨 두는 시간",
                choices,
                "정리한 뒤에도 이 시간 동안은 브라우저 다운로드 목록에서 그대로 열거나 끌어 쓸 수 있습니다.",
                "같은 드라이브에서는 남겨 두는 동안에도 용량을 두 배로 쓰지 않습니다."
        );
    }

    private JPanel autoStartCard() {
        boolean installed = AutoStart.installedProgram().isPresent();
        JCheckBox box = checkBox(context.settings().startWithWindows(), this::setAutoStart);
        box.setEnabled(installed);

        if (installed) {
            // 작업 관리자에서 껐을 수도 있으므로 실제 상태를 확인해 보여 준다.
            Background.run(AutoStart::isActive, box::setSelected, failure -> { });
        }
        return Parts.card(
                "컴퓨터를 켤 때 자동으로 실행",
                box,
                installed
                        ? "창 없이 작업 표시줄 오른쪽 아이콘으로만 시작합니다."
                        : "설치한 프로그램으로 실행했을 때 쓸 수 있습니다."
        );
    }

    private void setAutoStart(boolean active) {
        Background.run(
                () -> {
                    if (active) {
                        AutoStart.enable();
                    } else {
                        AutoStart.disable();
                    }
                    return active;
                },
                done -> context.changeSettings(settings -> settings.withStartWithWindows(done)),
                failure -> {
                    Dialogs.error(this, "자동 실행을 바꾸지 못했습니다.", failure);
                    refresh();
                }
        );
    }

    private JPanel browserOnlyCard() {
        return Parts.card(
                "브라우저로 받은 파일만 정리",
                checkBox(context.settings().browserDownloadsOnly(), value ->
                        context.changeSettings(settings -> settings.withBrowserDownloadsOnly(value))),
                "압축을 풀거나 직접 옮겨 넣은 파일은 그대로 둡니다. 끄면 새로 생긴 모든 파일을 정리합니다."
        );
    }

    private JPanel notifyCard() {
        return Parts.card(
                "정리할 때마다 알림",
                checkBox(context.settings().notifyWhenRouted(), value ->
                        context.changeSettings(settings -> settings.withNotifyWhenRouted(value))),
                "정리하지 못한 파일이 있을 때는 이 설정과 관계없이 알려 줍니다."
        );
    }

    private static JCheckBox checkBox(boolean selected, Consumer<Boolean> onChange) {
        JCheckBox box = Parts.transparent(new JCheckBox());
        box.setSelected(selected);
        box.addActionListener(event -> onChange.accept(box.isSelected()));
        return box;
    }

    private void openDataDirectory() {
        Path directory = context.paths().home();
        Background.run(
                () -> {
                    context.fileActions().open(directory);
                    return directory;
                },
                done -> { },
                failure -> Dialogs.error(this, "폴더를 열지 못했습니다.", failure)
        );
    }

    private static String version() {
        return System.getProperty("jpackage.app-version", "(개발 중)");
    }
}
