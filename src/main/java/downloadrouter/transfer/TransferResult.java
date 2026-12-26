package downloadrouter.transfer;

import java.nio.file.Path;

public record TransferResult(Path destination, TransferMethod method) {
}
