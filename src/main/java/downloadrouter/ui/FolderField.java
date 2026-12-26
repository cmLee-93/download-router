package downloadrouter.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.SystemFileChooser;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Component;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;

/** 폴더 이름을 적거나 Windows 창에서 고르는 칸. */
final class FolderField extends JPanel {

    private final Path watchDirectory;
    private final JTextField text = new JTextField(26);

    FolderField(Path watchDirectory, String folder) {
        super(new BorderLayout(6, 0));
        this.watchDirectory = watchDirectory;
        setOpaque(false);
        text.setText(folder);
        text.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "예: 압축파일");

        JButton browse = Parts.button("찾아보기…", this::browse);
        add(text, BorderLayout.CENTER);
        add(browse, BorderLayout.EAST);
    }

    JTextField textField() {
        return text;
    }

    String folder() {
        return text.getText().strip();
    }

    /** 적은 내용이 가리키는 폴더. 비어 있거나 폴더 이름으로 쓸 수 없으면 비어 있다. */
    Optional<Path> resolved() {
        if (folder().isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(watchDirectory.resolve(folder()).normalize());
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }

    /** 다운로드 폴더 아래를 골랐으면 하위 폴더 이름만 적는다. */
    private void browse() {
        choose(this, resolved().filter(Files::isDirectory).orElse(watchDirectory)).ifPresent(chosen -> text.setText(
                chosen.startsWith(watchDirectory) && !chosen.equals(watchDirectory)
                        ? watchDirectory.relativize(chosen).toString()
                        : chosen.toString()
        ));
    }

    static Optional<Path> choose(Component parent, Path start) {
        SystemFileChooser chooser = new SystemFileChooser();
        if (Files.isDirectory(start)) {
            chooser.setCurrentDirectory(start.toFile());
        }
        chooser.setFileSelectionMode(SystemFileChooser.DIRECTORIES_ONLY);
        return chooser.showOpenDialog(parent) == SystemFileChooser.APPROVE_OPTION
                ? Optional.of(chooser.getSelectedFile().toPath())
                : Optional.empty();
    }
}
