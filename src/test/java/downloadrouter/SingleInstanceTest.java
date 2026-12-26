package downloadrouter;

import downloadrouter.SingleInstance.Request;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("SingleInstance 테스트")
class SingleInstanceTest {

    @TempDir
    Path home;

    @Test
    @DisplayName("이미 실행 중이면 또 실행하지 않고, 끝난 뒤에는 다시 실행할 수 있다")
    void shouldAllowOnlyOne() throws Exception {
        try (SingleInstance ignored = SingleInstance.acquire(home).orElseThrow()) {
            assertEquals(Optional.empty(), SingleInstance.acquire(home));
        }
        SingleInstance.acquire(home).orElseThrow().close();
    }

    @Test
    @DisplayName("또 실행하면 먼저 켜진 쪽에 창을 열어 달라고 전한다")
    void shouldDeliverRequests() throws Exception {
        BlockingQueue<Request> received = new LinkedBlockingQueue<>();
        try (SingleInstance instance = SingleInstance.acquire(home).orElseThrow()) {
            instance.listen(received::add);

            SingleInstance.send(home, Request.SHOW);
            assertEquals(Request.SHOW, received.poll(3, TimeUnit.SECONDS));
            SingleInstance.send(home, Request.SHOW);
            assertEquals(Request.SHOW, received.poll(3, TimeUnit.SECONDS));
        }
    }

    @Test
    @DisplayName("예전에 남은 요청은 다음에 켤 때 따르지 않는다")
    void shouldDiscardOldRequests() throws Exception {
        SingleInstance.acquire(home).orElseThrow().close();
        SingleInstance.send(home, Request.QUIT);

        BlockingQueue<Request> received = new LinkedBlockingQueue<>();
        try (SingleInstance instance = SingleInstance.acquire(home).orElseThrow()) {
            instance.listen(received::add);
            assertNull(received.poll(300, TimeUnit.MILLISECONDS));
        }
    }

    @Test
    @DisplayName("끝내 달라고 하고 실제로 끝날 때까지 기다린다")
    void shouldWaitUntilRunningInstanceQuits() throws Exception {
        CountDownLatch quit = new CountDownLatch(1);
        SingleInstance instance = SingleInstance.acquire(home).orElseThrow();
        instance.listen(request -> quit.countDown());
        Thread running = Thread.ofPlatform().start(() -> {
            try (instance) {
                quit.await();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertTrue(SingleInstance.quitRunning(home, Duration.ofSeconds(5)));
        running.join();
    }

    @Test
    @DisplayName("끝나지 않으면 정해진 시간까지만 기다린다")
    void shouldGiveUpWaiting() throws Exception {
        try (SingleInstance ignored = SingleInstance.acquire(home).orElseThrow()) {
            assertFalse(SingleInstance.quitRunning(home, Duration.ofMillis(300)));
        }
    }
}
