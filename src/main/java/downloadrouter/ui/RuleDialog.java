package downloadrouter.ui;

import com.formdev.flatlaf.FlatClientProperties;
import downloadrouter.config.RoutingRule;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** 규칙 하나를 만들거나 고치는 창. */
final class RuleDialog extends JDialog {

    private final Path watchDirectory;
    private final RoutingRule initial;
    private final JTextField name = new JTextField(26);
    private final JTextField extensions = new JTextField(26);
    private final JTextField sites = new JTextField(26);
    private final JTextField namePatterns = new JTextField(26);
    private final FolderField destination;
    private final JCheckBox open = new JCheckBox("정리한 뒤 바로 열기");
    private final JLabel message = Parts.secondary(" ");
    private final JButton save = new JButton("저장");

    private RoutingRule result;

    private RuleDialog(Window owner, String title, RoutingRule rule, Path watchDirectory) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        this.watchDirectory = watchDirectory;
        this.initial = rule;
        this.destination = new FolderField(watchDirectory, rule.destination());

        name.setText(rule.name());
        name.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "비워 두면 폴더 이름을 씁니다");
        extensions.setText(String.join(", ", rule.extensions()));
        extensions.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "예: zip, 7z");
        sites.setText(String.join(", ", rule.sites()));
        sites.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "예: example.com");
        namePatterns.setText(String.join(", ", rule.namePatterns()));
        namePatterns.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, "예: 견적서, 2026*");
        open.setSelected(rule.openAfterRouting());

        JPanel form = new JPanel(new GridBagLayout());
        addRow(form, 0, "이름", name);
        addNote(form, 1, "아래 조건 중 적은 것이 모두 맞는 파일에 적용합니다. 쉼표로 여러 개를 적을 수 있습니다.");
        addRow(form, 2, "확장자", extensions);
        addRow(form, 3, "받은 사이트", sites);
        addRow(form, 4, "파일 이름", namePatterns);
        addNote(form, 5, " ");
        addRow(form, 6, "보낼 폴더", destination);
        addRow(form, 7, "", open);
        addRow(form, 8, "", message);

        save.addActionListener(event -> save());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(save);
        buttons.add(Parts.button("취소", this::dispose));

        JPanel content = Parts.padded(new JPanel(new BorderLayout(0, 18)), 22, 24, 18, 18);
        content.add(form, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);

        Stream.of(name, extensions, sites, namePatterns, destination.textField())
                .forEach(field -> Parts.onTextChange(field, this::validateInput));
        getRootPane().setDefaultButton(save);
        getRootPane().registerKeyboardAction(
                event -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        validateInput();
        message.setPreferredSize(new Dimension(0, message.getPreferredSize().height));
        setResizable(false);
        pack();
        setLocationRelativeTo(owner);

        JTextField firstEmpty = rule.hasCondition() && rule.destination().isEmpty() ? destination.textField() : name;
        SwingUtilities.invokeLater(firstEmpty::requestFocusInWindow);
    }

    /** 저장하면 새 규칙을, 취소하면 빈 값을 돌려준다. */
    static Optional<RoutingRule> edit(Component parent, String title, RoutingRule rule, Path watchDirectory) {
        RuleDialog dialog = new RuleDialog(SwingUtilities.getWindowAncestor(parent), title, rule, watchDirectory);
        dialog.setVisible(true);
        return Optional.ofNullable(dialog.result);
    }

    private RoutingRule read() {
        String folder = destination.folder();
        String ruleName = name.getText().isBlank() ? folder : name.getText();
        return new RoutingRule(
                ruleName, initial.enabled(),
                split(extensions, "[,;\\s]+"), split(sites, "[,;\\s]+"), split(namePatterns, "[,;]+"),
                folder, open.isSelected()
        );
    }

    private static List<String> split(JTextField field, String separator) {
        return Stream.of(field.getText().split(separator)).map(String::strip).filter(value -> !value.isEmpty()).toList();
    }

    private void validateInput() {
        Optional<Path> folder = destination.resolved();
        boolean ready = false;
        if (!read().hasCondition()) {
            message.setText("확장자, 받은 사이트, 파일 이름 중 하나는 적어 주세요.");
        } else if (destination.folder().isEmpty()) {
            message.setText("보낼 폴더를 적어 주세요.");
        } else if (folder.isEmpty()) {
            message.setText("폴더 이름에 쓸 수 없는 글자가 있습니다.");
        } else if (folder.get().equals(watchDirectory)) {
            message.setText("다운로드 폴더가 아닌 다른 폴더를 적어 주세요.");
        } else {
            message.setText(folder.get().toString());
            ready = true;
        }
        save.setEnabled(ready);
    }

    private void save() {
        result = read();
        dispose();
    }

    private static void addRow(JPanel form, int row, String label, JComponent field) {
        GridBagConstraints left = constraints(row, 0);
        left.insets = new Insets(5, 0, 5, 16);
        form.add(new JLabel(label), left);

        GridBagConstraints right = constraints(row, 1);
        right.fill = GridBagConstraints.HORIZONTAL;
        right.weightx = 1;
        right.insets = new Insets(5, 0, 5, 6);
        form.add(field, right);
    }

    private static void addNote(JPanel form, int row, String text) {
        GridBagConstraints whole = constraints(row, 0);
        whole.gridwidth = 2;
        whole.insets = new Insets(10, 0, 4, 0);
        form.add(Parts.secondary(text), whole);
    }

    private static GridBagConstraints constraints(int row, int column) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = column;
        constraints.gridy = row;
        constraints.anchor = GridBagConstraints.LINE_START;
        return constraints;
    }
}
