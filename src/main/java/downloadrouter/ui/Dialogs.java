package downloadrouter.ui;

import javax.swing.JOptionPane;
import java.awt.Component;
import java.nio.file.NoSuchFileException;
import java.util.logging.Level;
import java.util.logging.Logger;

final class Dialogs {

    private static final Logger LOG = Logger.getLogger(Dialogs.class.getName());
    private static final String TITLE = "Download Router";

    private Dialogs() {
    }

    static void error(Component parent, String message, Throwable cause) {
        LOG.log(Level.WARNING, message, cause);
        String detail = cause instanceof NoSuchFileException
                ? "파일이 그 자리에 없습니다. 지웠거나 다른 곳으로 옮긴 것 같습니다."
                : cause.getMessage();
        JOptionPane.showMessageDialog(parent, message + "\n" + detail, TITLE, JOptionPane.WARNING_MESSAGE);
    }

    static void inform(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, TITLE, JOptionPane.PLAIN_MESSAGE);
    }

    static boolean confirm(Component parent, String message, String yes) {
        Object[] options = {yes, "취소"};
        return JOptionPane.showOptionDialog(
                parent, message, TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]
        ) == 0;
    }
}
