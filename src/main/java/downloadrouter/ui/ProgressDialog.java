package downloadrouter.ui;

import downloadrouter.engine.CleanupResult;
import downloadrouter.engine.Progress;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

/** 많은 파일을 옮기는 동안 진행 상황을 보여 주고, 중간에 멈출 수 있게 한다. */
final class ProgressDialog extends JDialog implements Progress {

    private static final int REFRESH_MILLIS = 80;

    private final JProgressBar bar = new JProgressBar();
    private final JLabel count = Parts.secondary(" ");
    private final Timer refresh = new Timer(REFRESH_MILLIS, event -> showProgress());

    private volatile int done;
    private volatile int total;
    private volatile boolean cancelled;

    private ProgressDialog(Window owner, String title) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        JButton stop = new JButton("멈추기");
        stop.addActionListener(event -> {
            cancelled = true;
            stop.setEnabled(false);
        });
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(count, BorderLayout.WEST);
        bottom.add(stop, BorderLayout.EAST);

        JPanel content = Parts.padded(new JPanel(new BorderLayout(0, 14)), 22, 24, 18, 24);
        content.add(new JLabel(title), BorderLayout.NORTH);
        content.add(bar, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        content.setPreferredSize(new Dimension(420, 150));
        setContentPane(content);
        setResizable(false);
        pack();
        setLocationRelativeTo(owner);
    }

    /** 작업이 끝나거나 멈출 때까지 다른 화면을 막아 둔다. */
    static void run(
            Window owner,
            String title,
            Function<Progress, CompletableFuture<CleanupResult>> work,
            Consumer<CleanupResult> onDone
    ) {
        ProgressDialog dialog = new ProgressDialog(owner, title);
        Background.whenDone(
                work.apply(dialog),
                result -> {
                    dialog.close();
                    onDone.accept(result);
                },
                failure -> {
                    dialog.close();
                    Dialogs.error(owner, "작업을 끝내지 못했습니다.", failure);
                }
        );
        dialog.refresh.start();
        dialog.setVisible(true);
    }

    @Override
    public void advanced(int newDone, int newTotal) {
        done = newDone;
        total = newTotal;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    private void showProgress() {
        if (total > 0) {
            bar.setMaximum(total);
            bar.setValue(done);
            count.setText(String.format("%,d / %,d", done, total));
        }
    }

    private void close() {
        refresh.stop();
        dispose();
    }
}
