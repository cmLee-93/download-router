package downloadrouter.ui;

import javax.swing.SwingUtilities;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/** 시간이 걸릴 수 있는 일은 뒤에서 하고, 끝나면 화면 스레드에서 이어 간다. */
final class Background {

    private Background() {
    }

    static <T> void run(Callable<T> task, Consumer<T> onDone, Consumer<Throwable> onFailure) {
        CompletableFuture<T> future = CompletableFuture.supplyAsync(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        });
        whenDone(future, onDone, onFailure);
    }

    static <T> void whenDone(CompletableFuture<T> future, Consumer<T> onDone, Consumer<Throwable> onFailure) {
        future.whenComplete((result, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure == null) {
                onDone.accept(result);
            } else {
                onFailure.accept(failure instanceof CompletionException ? failure.getCause() : failure);
            }
        }));
    }
}
