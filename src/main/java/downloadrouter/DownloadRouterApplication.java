package downloadrouter;

import downloadrouter.config.AppConfig;
import downloadrouter.watcher.DirectoryWatcher;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Path;

public class DownloadRouterApplication extends Application {

    private DirectoryWatcher directoryWatcher;

    @Override
    public void start(Stage stage) throws Exception {
        Label label = new Label("Download Router");
        Scene scene = new Scene(label, 400, 200);
        stage.setTitle("Download Router");
        stage.setScene(scene);
        stage.show();

        startDirectoryWatcher();
    }

    private void startDirectoryWatcher() throws IOException {
        AppConfig config = AppConfig.load();
        Path downloadDirectory = config.getWatchDirectory();
        directoryWatcher = new DirectoryWatcher(
                downloadDirectory,
                path -> System.out.println("[Watcher] 새 항목 감지: " + path)
        );

        Thread watcherThread = new Thread(directoryWatcher::start, "directory-watcher");

        watcherThread.setDaemon(true);
        watcherThread.start();
    }

    @Override
    public void stop() throws Exception {
        if (directoryWatcher != null) {
            directoryWatcher.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
