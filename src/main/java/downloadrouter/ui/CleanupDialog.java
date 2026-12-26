package downloadrouter.ui;

import downloadrouter.engine.CleanupPlan;
import downloadrouter.engine.CleanupResult;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 프로그램을 쓰기 전부터 쌓여 있던 파일을, 어디로 갈지 미리 보고 고른 것만 정리하는 창. */
final class CleanupDialog extends JDialog {

    private final AppContext context;
    private final Map<JCheckBox, CleanupPlan.Group> choices = new LinkedHashMap<>();
    private final JPanel body = new JPanel(new BorderLayout());
    private final JButton start = new JButton("정리하기");

    private CleanupDialog(Window owner, AppContext context) {
        super(owner, "쌓여 있던 파일 정리", ModalityType.APPLICATION_MODAL);
        this.context = context;

        start.setEnabled(false);
        start.addActionListener(event -> cleanUp());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(start);
        buttons.add(Parts.button("닫기", this::dispose));

        JPanel content = Parts.padded(new JPanel(new BorderLayout(0, 16)), 22, 24, 18, 18);
        content.add(
                Parts.column(
                        new JLabel("이미 있던 파일을 지금 규칙대로 나눕니다. 정리하기를 누르기 전에는 아무것도 옮기지 않습니다."),
                        Parts.gap(4),
                        Parts.secondary("내용까지 똑같은 파일은 하나만 남깁니다. 토렌트 파일을 열지는 않습니다."),
                        Parts.gap(2),
                        Parts.secondary("정리한 뒤에도 최근 정리에서 한 번에 되돌릴 수 있습니다.")
                ),
                BorderLayout.NORTH
        );
        body.add(Parts.secondary("파일을 살펴보는 중입니다…"), BorderLayout.NORTH);
        content.add(body, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);

        getRootPane().setDefaultButton(start);
        getRootPane().registerKeyboardAction(
                event -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW
        );
        setMinimumSize(new Dimension(620, 520));
        pack();
        setLocationRelativeTo(owner);
    }

    static void open(Component parent, AppContext context) {
        CleanupDialog dialog = new CleanupDialog(SwingUtilities.getWindowAncestor(parent), context);
        Background.whenDone(
                context.engine().planCleanup(),
                dialog::show,
                failure -> {
                    dialog.dispose();
                    Dialogs.error(parent, "다운로드 폴더를 살펴보지 못했습니다.", failure);
                }
        );
        dialog.setVisible(true);
    }

    private void show(CleanupPlan plan) {
        JPanel table = new JPanel(new GridBagLayout());
        int row = 0;
        for (boolean downloaded : List.of(true, false)) {
            List<CleanupPlan.Group> groups = plan.groups().stream()
                    .filter(group -> group.downloaded() == downloaded)
                    .toList();
            if (groups.isEmpty()) {
                continue;
            }
            addWide(table, row++, Parts.strong(downloaded ? "브라우저로 받은 파일" : "브라우저로 받은 기록이 없는 파일"));
            if (!downloaded) {
                addWide(table, row++, Parts.secondary("압축을 풀어 놓은 프로그램의 일부일 수 있어 빼 두었습니다. 필요하면 골라 주세요."));
            }
            for (CleanupPlan.Group group : groups) {
                addGroup(table, row++, group);
            }
            addWide(table, row++, new JLabel(" "));
        }
        if (choices.isEmpty()) {
            addWide(table, row++, new JLabel("정리할 파일이 없습니다."));
        }
        if (plan.untouched() > 0) {
            addWide(table, row, Parts.secondary("맞는 규칙이 없는 파일 " + Texts.count(plan.untouched()) + "는 그대로 둡니다."));
        }

        body.removeAll();
        body.add(new ScrollColumn(table), BorderLayout.CENTER);
        body.revalidate();
        body.repaint();
        showSelection();
    }

    private void addGroup(JPanel table, int row, CleanupPlan.Group group) {
        JCheckBox choice = new JCheckBox(group.rule().name() + "  →  " + group.rule().destination(), group.downloaded());
        choice.addActionListener(event -> showSelection());
        choices.put(choice, group);

        table.add(choice, cell(row, 0, 1, GridBagConstraints.LINE_START));
        table.add(new JLabel(Texts.count(group.files().size())), cell(row, 1, 0, GridBagConstraints.LINE_END));
        table.add(Parts.secondary(Texts.size(group.totalBytes())), cell(row, 2, 0, GridBagConstraints.LINE_END));
    }

    private static void addWide(JPanel table, int row, JComponent component) {
        GridBagConstraints whole = cell(row, 0, 1, GridBagConstraints.LINE_START);
        whole.gridwidth = 3;
        table.add(component, whole);
    }

    private static GridBagConstraints cell(int row, int column, double weight, int anchor) {
        return new GridBagConstraints(
                column, row, 1, 1, weight, 0, anchor,
                GridBagConstraints.NONE, new Insets(4, column == 0 ? 0 : 24, 4, 12), 0, 0
        );
    }

    private List<CleanupPlan.Group> selected() {
        return choices.entrySet().stream()
                .filter(choice -> choice.getKey().isSelected())
                .map(Map.Entry::getValue)
                .toList();
    }

    private void showSelection() {
        int files = selected().stream().mapToInt(group -> group.files().size()).sum();
        start.setEnabled(files > 0);
        start.setText(files > 0 ? Texts.count(files) + " 정리하기" : "정리하기");
    }

    private void cleanUp() {
        List<CleanupPlan.Group> groups = selected();
        Window owner = getOwner();
        dispose();
        ProgressDialog.run(
                owner,
                "쌓여 있던 파일을 정리하는 중입니다",
                progress -> context.engine().cleanUp(groups, progress),
                result -> Dialogs.inform(owner, describe(result))
        );
    }

    private static String describe(CleanupResult result) {
        String done = Texts.count(result.done()) + "를 정리했습니다. 최근 정리에서 한 번에 되돌릴 수 있습니다.";
        return result.failed() == 0
                ? done
                : done + "\n" + Texts.count(result.failed()) + "는 사용 중이거나 이름이 너무 길어 그대로 두었습니다.";
    }
}
